package com.gucardev.emqxlogtomqtt.mqtt;

import org.eclipse.paho.mqttv5.client.IMqttAsyncClient;
import org.eclipse.paho.mqttv5.common.MqttException;

@FunctionalInterface
public interface MqttClientFactory {
    IMqttAsyncClient create(String brokerUri, String clientId) throws MqttException;
}
