package com.gucardev.emqxlogtomqtt.mqtt;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.mqtt")
public record MqttProperties(boolean enabled, String brokerUri, String resource, String serviceClientId,
                             String serviceClientSecret, int messageBufferSize) {
}
