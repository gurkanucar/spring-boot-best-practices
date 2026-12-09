package com.gucardev.emqxlogtomqtt.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.gucardev.emqxlogtomqtt.mqtt.MessageBuffer;
import com.gucardev.emqxlogtomqtt.mqtt.MqttMessage;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationEventPublisher;

class DeviceMessageRouterTest {

    static final Instant NOW = Instant.parse("2026-10-04T10:00:00Z");

    MessageBuffer buffer = new MessageBuffer(10);
    DeviceStatusTracker tracker = mock(DeviceStatusTracker.class);
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    DeviceMessageRouter router = new DeviceMessageRouter(buffer, tracker, events);

    MqttMessage message(String topic, String payload) {
        return new MqttMessage(topic, payload, NOW);
    }

    @Test
    void telemetryGoesIntoTheBufferAndBecomesAnEvent() {
        router.handle(message("devices/esp32-01/telemetry", "{\"t\":21}"));

        assertThat(buffer.latest()).extracting(MqttMessage::payload).containsExactly("{\"t\":21}");
        verify(events).publishEvent(new DeviceTelemetryEvent("esp32-01", "{\"t\":21}", NOW));
    }

    @ParameterizedTest
    @ValueSource(strings = {"online", "ONLINE", "  Online \n"})
    void onlineInAnyCaseAndWithWhitespace(String payload) {
        router.handle(message("devices/esp32-01/status", payload));
        verify(tracker).update("esp32-01", true, NOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"offline", "OFFLINE", "offline\n"})
    void offlineInAnyCase(String payload) {
        router.handle(message("devices/esp32-01/status", payload));
        verify(tracker).update("esp32-01", false, NOW);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "maybe", "{\"status\":\"online\"}", "1"})
    void aStatusPayloadThatIsNeitherIsIgnoredWithoutAnException(String payload) {
        router.handle(message("devices/esp32-01/status", payload));
        verify(tracker, never()).update(any(), anyBoolean(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"devices/esp32-01/commands", "devices/esp32-01/x/telemetry", "devices//status",
            "users/u1/hello", "devices/telemetry", "$SYS/brokers", ""})
    void otherTopicsAreIgnored(String topic) {
        router.handle(message(topic, "online"));
        verify(tracker, never()).update(any(), anyBoolean(), any());
        verify(events, never()).publishEvent(any(Object.class));
        assertThat(buffer.latest()).isEmpty();
    }
}
