package com.gucardev.emqxlogtomqtt.mqtt;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class MessageBufferTest {

    MqttMessage message(int n) {
        return new MqttMessage("devices/d/telemetry", "m" + n, Instant.EPOCH);
    }

    @Test
    void keepsTheLastNMessagesOldestFirst() {
        var buffer = new MessageBuffer(3);
        for (int i = 1; i <= 5; i++) buffer.add(message(i));
        assertThat(buffer.latest()).extracting(MqttMessage::payload).containsExactly("m3", "m4", "m5");
    }

    @Test
    void startsEmpty() {
        assertThat(new MessageBuffer(3).latest()).isEmpty();
    }
}
