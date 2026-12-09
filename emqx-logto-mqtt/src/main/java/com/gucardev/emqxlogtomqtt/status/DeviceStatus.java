package com.gucardev.emqxlogtomqtt.status;

import java.time.Instant;

/** The last status a device announced on devices/{clientid}/status. */
public record DeviceStatus(String clientId, boolean online, Instant changedAt) {
}
