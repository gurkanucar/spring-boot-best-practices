package com.gucardev.emqxlogtomqtt.mqtt;

/** What the application does with a received message; the connection itself does not know. */
@FunctionalInterface
public interface MqttMessageHandler {
    void handle(MqttMessage message);
}
