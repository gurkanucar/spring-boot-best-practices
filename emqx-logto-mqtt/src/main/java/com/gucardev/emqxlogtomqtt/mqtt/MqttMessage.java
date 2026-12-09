package com.gucardev.emqxlogtomqtt.mqtt;

import java.time.Instant;

public record MqttMessage(String topic, String payload, Instant receivedAt) {
}
