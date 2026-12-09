package com.gucardev.emqxlogtomqtt.device;

import java.util.Set;

/** An authenticated device: what the rest of the application may know about it (never the hash). */
public record DevicePrincipal(String clientId, Set<String> permissions) {
}
