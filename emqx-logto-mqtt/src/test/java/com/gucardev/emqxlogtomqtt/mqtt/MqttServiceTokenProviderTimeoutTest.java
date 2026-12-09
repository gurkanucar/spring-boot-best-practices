package com.gucardev.emqxlogtomqtt.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.client.autoconfigure.HttpClientAutoConfiguration;
import org.springframework.boot.http.client.autoconfigure.imperative.ImperativeHttpClientAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

/**
 * The token request runs on the single MQTT scheduler thread, so a Logto that accepts the connection and
 * then never answers must end in an exception, not in a hung reconnect loop. The timeouts come from the
 * global HTTP client properties that application.yaml sets; this test uses the same property names with a
 * shorter read timeout.
 */
class MqttServiceTokenProviderTimeoutTest {

    @Test
    void aLogtoThatNeverAnswersFailsWithinTheReadTimeout() throws Exception {
        var release = new CountDownLatch(1);
        HttpServer logto = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        logto.createContext("/oidc/token", exchange -> {
            try {
                release.await(30, TimeUnit.SECONDS);   // accept the request, never answer
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });
        logto.start();
        try {
            new ApplicationContextRunner()
                    .withConfiguration(AutoConfigurations.of(HttpClientAutoConfiguration.class,
                            ImperativeHttpClientAutoConfiguration.class, RestClientAutoConfiguration.class))
                    .withPropertyValues("spring.http.clients.connect-timeout=5s", "spring.http.clients.read-timeout=1s")
                    .run(context -> {
                        RestClient.Builder builder = context.getBean(RestClient.Builder.class);
                        var props = new MqttProperties(true, "tcp://x", "mqtt://emqx", "svc-id", "svc-secret", 10);
                        var provider = new MqttServiceTokenProvider(builder, props,
                                "http://127.0.0.1:" + logto.getAddress().getPort() + "/oidc/token",
                                java.time.Clock.systemUTC());

                        assertTimeoutPreemptively(Duration.ofSeconds(20),
                                () -> assertThatThrownBy(provider::token).isNotNull());
                    });
        } finally {
            release.countDown();
            logto.stop(0);
        }
        assertThat(release.getCount()).isZero();
    }
}
