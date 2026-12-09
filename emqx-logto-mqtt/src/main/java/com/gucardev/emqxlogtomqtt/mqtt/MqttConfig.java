package com.gucardev.emqxlogtomqtt.mqtt;

import org.eclipse.paho.mqttv5.client.MqttAsyncClient;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MqttConfig {

    @Bean
    MessageBuffer messageBuffer(MqttProperties properties) {
        return new MessageBuffer(properties.messageBufferSize());
    }

    @Bean(initMethod = "start", destroyMethod = "stop")
    @ConditionalOnProperty(name = "app.mqtt.enabled", havingValue = "true", matchIfMissing = true)
    MqttConnection mqttConnection(MqttServiceTokenProvider tokens, MqttMessageHandler handler, MqttProperties properties) {
        MqttClientFactory factory = (uri, clientId) -> new MqttAsyncClient(uri, clientId, new MemoryPersistence());
        return new MqttConnection(tokens, factory, handler, properties.brokerUri());
    }
}
