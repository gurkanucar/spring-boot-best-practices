package com.gucardev.emqxlogtomqtt.mqttauth;

import com.gucardev.emqxlogtomqtt.device.DeviceAuthenticationService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Called by EMQX for every MQTT connection that is not a Logto JWT (a device). Answers from the device
 * table. A deny is still HTTP 200: EMQX ignores the body of a 4xx/5xx and moves on to the next
 * authenticator, and "deny" is the answer we want here.
 */
@RestController
public class MqttAuthController {

    private final DeviceAuthenticationService devices;

    public MqttAuthController(DeviceAuthenticationService devices) {
        this.devices = devices;
    }

    @PostMapping("/internal/mqtt/auth")
    public MqttAuthResponse authenticate(@RequestBody MqttAuthRequest request) {
        return devices.authenticate(request.clientid(), request.password())
                .map(device -> MqttAuthResponse.allowOwnSubtree())
                .orElseGet(MqttAuthResponse::deny);
    }
}
