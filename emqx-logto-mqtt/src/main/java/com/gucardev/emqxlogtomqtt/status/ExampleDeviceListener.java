package com.gucardev.emqxlogtomqtt.status;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Where per-device business logic goes: react to events, look the device up by {@code clientId}.
 * {@code @Async} matters: events are published on the MQTT client's own thread, and blocking it (a
 * database call, an HTTP request) would hold up every incoming message.
 */
@Component
class ExampleDeviceListener {

    private static final Logger log = LoggerFactory.getLogger(ExampleDeviceListener.class);

    @Async
    @EventListener
    void onStatusChanged(DeviceStatusChangedEvent event) {
        log.info("Device {} is now {}", event.clientId(), event.online() ? "online" : "offline");
        // e.g. a device in a "greenhouse" group going offline: alert, open a ticket, mark readings stale.
    }

    @Async
    @EventListener
    void onTelemetry(DeviceTelemetryEvent event) {
        log.debug("Telemetry from {}: {}", event.clientId(), event.payload());
        // e.g. parse event.payload(), compare with the thresholds configured for this device, store it.
    }
}
