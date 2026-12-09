package com.gucardev.emqxlogtomqtt.web;

import com.gucardev.emqxlogtomqtt.mqtt.MessageBuffer;
import com.gucardev.emqxlogtomqtt.mqtt.MqttConnection;
import com.gucardev.emqxlogtomqtt.mqtt.MqttMessage;
import com.gucardev.emqxlogtomqtt.status.DeviceStatus;
import com.gucardev.emqxlogtomqtt.status.DeviceStatusTracker;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/mqtt")
public class MqttApiController {

    /** The id (a device's Logto client id) becomes a topic level, so no '/', '#' or '+'. */
    private static final Pattern DEVICE_ID = Pattern.compile("[A-Za-z0-9._-]{3,64}");

    /** Commands are small control messages; the cap keeps a caller from pushing arbitrarily large frames into the broker. */
    private static final int MAX_PAYLOAD_LENGTH = 4096;

    public record CommandRequest(String payload) {
    }

    // ObjectProvider: the connection bean is absent when app.mqtt.enabled=false, and the context must still start.
    private final ObjectProvider<MqttConnection> connection;
    private final MessageBuffer buffer;
    private final DeviceStatusTracker tracker;

    public MqttApiController(ObjectProvider<MqttConnection> connection, MessageBuffer buffer, DeviceStatusTracker tracker) {
        this.connection = connection;
        this.buffer = buffer;
        this.tracker = tracker;
    }

    @PostMapping("/commands/{deviceId}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_commands:write')")
    public void command(@PathVariable String deviceId, @RequestBody CommandRequest request) {
        if (!DEVICE_ID.matcher(deviceId).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid device id");
        }
        if (request == null || request.payload() == null || request.payload().length() > MAX_PAYLOAD_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "payload is required and at most " + MAX_PAYLOAD_LENGTH + " characters");
        }
        MqttConnection mqtt = connection.getIfAvailable();
        if (mqtt == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "MQTT is disabled");
        }
        try {
            mqtt.publish("devices/" + deviceId + "/commands", request.payload());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        }
    }

    @GetMapping("/messages")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_telemetry:read')")
    public List<MqttMessage> messages() {
        return buffer.latest();
    }

    /** The clientId is the device's Logto client id, the same id as in the topic {@code devices/<id>/status}. */
    @GetMapping("/devices/status")
    @PreAuthorize("hasRole('ADMIN') or hasAuthority('SCOPE_telemetry:read')")
    public List<DeviceStatus> deviceStatuses() {
        return tracker.all();
    }
}
