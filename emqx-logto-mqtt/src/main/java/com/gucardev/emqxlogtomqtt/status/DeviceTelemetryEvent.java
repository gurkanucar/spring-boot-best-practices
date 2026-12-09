package com.gucardev.emqxlogtomqtt.status;

import java.time.Instant;

/** A device published telemetry. {@code payload} is the message as sent (UTF-8 text). */
public record DeviceTelemetryEvent(String clientId, String payload, Instant at) {
}
