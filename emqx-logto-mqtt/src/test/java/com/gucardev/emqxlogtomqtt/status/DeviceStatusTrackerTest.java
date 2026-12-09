package com.gucardev.emqxlogtomqtt.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class DeviceStatusTrackerTest {

    static final Instant T1 = Instant.parse("2026-10-04T10:00:00Z");
    static final Instant T2 = Instant.parse("2026-10-04T10:05:00Z");

    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    DeviceStatusTracker tracker = new DeviceStatusTracker(events);

    @Test
    void aDeviceNeverSeenHasNoStatus() {
        assertThat(tracker.status("esp32-01")).isEmpty();
    }

    @Test
    void remembersTheLastStatusAndWhenItChanged() {
        tracker.update("esp32-01", true, T1);
        tracker.update("esp32-01", false, T2);
        assertThat(tracker.status("esp32-01")).contains(new DeviceStatus("esp32-01", false, T2));
    }

    @Test
    void everyRealChangeFiresOneEventIncludingTheFirstStatusSeen() {
        tracker.update("esp32-01", true, T1);
        tracker.update("esp32-01", false, T2);

        var captor = ArgumentCaptor.forClass(Object.class);
        verify(events, times(2)).publishEvent(captor.capture());
        assertThat(captor.getAllValues()).containsExactly(
                new DeviceStatusChangedEvent("esp32-01", true, T1),
                new DeviceStatusChangedEvent("esp32-01", false, T2));
    }

    // A reconnecting device publishes "online" again, and a broker restart replays retained messages.
    @Test
    void theSameStatusAgainFiresNothingAndKeepsTheOriginalTime() {
        tracker.update("esp32-01", true, T1);
        tracker.update("esp32-01", true, T2);

        verify(events, times(1)).publishEvent(any(Object.class));
        assertThat(tracker.status("esp32-01")).contains(new DeviceStatus("esp32-01", true, T1));
    }

    @Test
    void devicesAreIndependent() {
        tracker.update("a-device", true, T1);
        tracker.update("b-device", false, T1);
        assertThat(tracker.status("a-device").orElseThrow().online()).isTrue();
        assertThat(tracker.status("b-device").orElseThrow().online()).isFalse();
        verify(events, never()).publishEvent(new DeviceStatusChangedEvent("a-device", false, T1));
    }

    @Test
    void allIsEmptyWhenNothingWasSeen() {
        assertThat(tracker.all()).isEmpty();
    }

    @Test
    void allIsASnapshotSortedByClientId() {
        tracker.update("b-client", false, T2);
        tracker.update("a-client", true, T1);
        List<DeviceStatus> snapshot = tracker.all();
        assertThat(snapshot).containsExactly(new DeviceStatus("a-client", true, T1), new DeviceStatus("b-client", false, T2));
        tracker.update("c-client", true, T2);
        assertThat(snapshot).hasSize(2);   // a copy: later updates do not leak into it
    }
}
