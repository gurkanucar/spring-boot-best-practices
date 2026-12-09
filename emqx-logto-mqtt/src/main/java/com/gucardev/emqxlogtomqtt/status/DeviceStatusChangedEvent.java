package com.gucardev.emqxlogtomqtt.status;

import java.time.Instant;

/** A device went online or offline. Listen with {@code @EventListener} for logic that belongs to a device. */
public record DeviceStatusChangedEvent(String clientId, boolean online, Instant at) {
}
