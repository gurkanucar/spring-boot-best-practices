package com.gucardev.emqxlogtomqtt.status;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Last known online/offline state per device (keyed by its Logto client id), from the status messages
 * the devices (and, through their Last Will, the broker) publish. In memory: after a restart the retained status messages refill it as
 * soon as the connection to EMQX is back. The state is what the device last announced: a hint for
 * dashboards and business logic, never a security decision.
 */
@Component
public class DeviceStatusTracker {

    private final Map<String, DeviceStatus> statuses = new ConcurrentHashMap<>();
    private final ApplicationEventPublisher events;

    public DeviceStatusTracker(ApplicationEventPublisher events) {
        this.events = events;
    }

    public void update(String clientId, boolean online, Instant at) {
        boolean[] changed = {false};
        statuses.compute(clientId, (id, current) -> {
            if (current != null && current.online() == online) {
                return current;   // the same status again: keep the time it first changed
            }
            changed[0] = true;
            return new DeviceStatus(id, online, at);
        });
        if (changed[0]) {
            events.publishEvent(new DeviceStatusChangedEvent(clientId, online, at));
        }
    }

    public Optional<DeviceStatus> status(String clientId) {
        return Optional.ofNullable(statuses.get(clientId));
    }

    /** A snapshot sorted by client id (the device's Logto client id), so the output is stable for the API and the page. */
    public List<DeviceStatus> all() {
        return statuses.values().stream().sorted(Comparator.comparing(DeviceStatus::clientId)).toList();
    }
}
