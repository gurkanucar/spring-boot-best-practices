package com.gucardev.emqxlogtomqtt.mqtt;

public interface MqttTokenSource {
    /** A currently valid MQTT access token. */
    String token();

    /** The MQTT username: EMQX checks that it equals the token's {@code sub}. */
    String clientId();
}
