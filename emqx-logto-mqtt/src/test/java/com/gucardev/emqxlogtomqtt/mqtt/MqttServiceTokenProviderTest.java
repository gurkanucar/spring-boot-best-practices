package com.gucardev.emqxlogtomqtt.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class MqttServiceTokenProviderTest {

    static final String URI = "http://logto/oidc/token";

    static class MutableClock extends Clock {
        final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-10-04T10:00:00Z"));
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId z) { return this; }
        public Instant instant() { return now.get(); }
    }

    RestClient.Builder builder = RestClient.builder();
    MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    MutableClock clock = new MutableClock();
    MqttProperties props = new MqttProperties(true, "tcp://x", "mqtt://emqx", "svc-id", "svc-secret", 10);
    MqttServiceTokenProvider provider = new MqttServiceTokenProvider(builder, props, URI, clock);

    @Test
    void asksLogtoWithClientCredentialsAndTheMqttResource() {
        server.expect(requestTo(URI)).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Basic c3ZjLWlkOnN2Yy1zZWNyZXQ="))
                .andExpect(content().string(Matchers.containsString("grant_type=client_credentials")))
                .andExpect(content().string(Matchers.containsString("resource=mqtt%3A%2F%2Femqx")))
                .andRespond(withSuccess("{\"access_token\":\"t1\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        assertThat(provider.token()).isEqualTo("t1");
        server.verify();
    }

    @Test
    void cachesUntilShortlyBeforeExpiryThenAsksAgain() {
        server.expect(requestTo(URI)).andRespond(withSuccess("{\"access_token\":\"t1\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(URI)).andRespond(withSuccess("{\"access_token\":\"t2\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        assertThat(provider.token()).isEqualTo("t1");
        clock.now.set(Instant.parse("2026-10-04T10:30:00Z"));   // 30 min in: still cached
        assertThat(provider.token()).isEqualTo("t1");
        clock.now.set(Instant.parse("2026-10-04T10:59:45Z"));   // 15 s before expiry: inside the 30 s margin
        assertThat(provider.token()).isEqualTo("t2");
        server.verify();
    }

    @Test
    void clientIdIsTheMqttUsername() {
        assertThat(provider.clientId()).isEqualTo("svc-id");
    }
}
