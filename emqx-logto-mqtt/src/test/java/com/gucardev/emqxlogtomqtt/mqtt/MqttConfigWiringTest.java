package com.gucardev.emqxlogtomqtt.mqtt;

import static org.assertj.core.api.Assertions.assertThat;

import com.gucardev.emqxlogtomqtt.status.DeviceMessageRouter;
import com.gucardev.emqxlogtomqtt.status.DeviceStatusTracker;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * No application context is started by the other tests, so this checks that the MQTT beans wire together
 * (including the RestClient.Builder bean from Boot) and that app.mqtt.enabled switches the connection off.
 */
class MqttConfigWiringTest {

    // Unreachable on purpose: the connection retries in the background and is stopped when the context closes.
    ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RestClientAutoConfiguration.class))
            .withUserConfiguration(MqttConfig.class, EnableProps.class, MqttServiceTokenProvider.class,
                    DeviceMessageRouter.class, DeviceStatusTracker.class)
            .withPropertyValues("app.logto.token-uri=http://127.0.0.1:1/oidc/token",
                    "app.mqtt.broker-uri=tcp://127.0.0.1:1", "app.mqtt.resource=mqtt://emqx",
                    "app.mqtt.service-client-id=svc", "app.mqtt.service-client-secret=secret",
                    "app.mqtt.message-buffer-size=5");

    @EnableConfigurationProperties(MqttProperties.class)
    static class EnableProps {
    }

    @Test
    void theBeansWireTogetherAndTheRouterIsTheHandler() {
        runner.withPropertyValues("app.mqtt.enabled=true").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(MqttConnection.class);
            assertThat(context).hasSingleBean(MessageBuffer.class);
            assertThat(context.getBean(MqttMessageHandler.class)).isInstanceOf(DeviceMessageRouter.class);
        });
    }

    @Test
    void disablingMqttLeavesOutTheConnection() {
        runner.withPropertyValues("app.mqtt.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(MqttConnection.class);
        });
    }
}
