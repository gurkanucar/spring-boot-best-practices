package com.gucardev.emqxlogtomqtt.status;

import com.gucardev.emqxlogtomqtt.mqtt.MessageBuffer;
import com.gucardev.emqxlogtomqtt.mqtt.MqttMessage;
import com.gucardev.emqxlogtomqtt.mqtt.MqttMessageHandler;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Turns what the MQTT connection receives into application state and events:
 * {@code devices/{id}/telemetry} and {@code devices/{id}/status}. The device id in the topic can be
 * trusted: EMQX only lets a device publish under its own {@code devices/{clientid}/}.
 */
@Component
public class DeviceMessageRouter implements MqttMessageHandler {

    private static final Logger log = LoggerFactory.getLogger(DeviceMessageRouter.class);
    private static final Pattern TOPIC = Pattern.compile("devices/([^/]+)/(telemetry|status)");

    private final MessageBuffer buffer;
    private final DeviceStatusTracker tracker;
    private final ApplicationEventPublisher events;

    public DeviceMessageRouter(MessageBuffer buffer, DeviceStatusTracker tracker, ApplicationEventPublisher events) {
        this.buffer = buffer;
        this.tracker = tracker;
        this.events = events;
    }

    @Override
    public void handle(MqttMessage message) {
        Matcher matcher = TOPIC.matcher(message.topic());
        if (!matcher.matches()) {
            return;
        }
        String clientId = matcher.group(1);
        if (matcher.group(2).equals("telemetry")) {
            buffer.add(message);
            events.publishEvent(new DeviceTelemetryEvent(clientId, message.payload(), message.receivedAt()));
            return;
        }
        String payload = message.payload().trim();
        if (payload.equalsIgnoreCase("online")) {
            tracker.update(clientId, true, message.receivedAt());
        } else if (payload.equalsIgnoreCase("offline")) {
            tracker.update(clientId, false, message.receivedAt());
        } else {
            // A device's own firmware bug must not reach anything but the log.
            log.warn("Ignoring status of {}: expected online or offline", clientId);
        }
    }
}
