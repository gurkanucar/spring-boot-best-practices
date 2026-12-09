package com.gucardev.emqxlogtomqtt.mqttauth;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** What EMQX's HTTP authenticator posts (body template in docker/emqx/emqx.conf). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MqttAuthRequest(String clientid, String password) {
}
