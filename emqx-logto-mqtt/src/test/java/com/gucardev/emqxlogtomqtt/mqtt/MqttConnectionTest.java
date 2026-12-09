package com.gucardev.emqxlogtomqtt.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.paho.mqttv5.client.IMqttAsyncClient;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MqttConnectionTest {

    AtomicInteger tokensIssued = new AtomicInteger();
    MqttTokenSource tokens = new MqttTokenSource() {
        public String token() { return "token-" + tokensIssued.incrementAndGet(); }
        public String clientId() { return "svc-id"; }
    };
    IMqttAsyncClient paho = mock(IMqttAsyncClient.class);
    List<com.gucardev.emqxlogtomqtt.mqtt.MqttMessage> handled = new ArrayList<>();
    MqttConnection connection = new MqttConnection(tokens, (uri, id) -> paho, handled::add, "tcp://localhost:1884");

    @Test
    void connectsWithTheTokenAsPasswordAndTheClientIdAsUsername() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenReturn(mock(IMqttToken.class));
        connection.connect();

        var options = ArgumentCaptor.forClass(MqttConnectionOptions.class);
        verify(paho).connect(options.capture());
        assertThat(options.getValue().getUserName()).isEqualTo("svc-id");
        assertThat(new String(options.getValue().getPassword())).isEqualTo("token-1");
        assertThat(options.getValue().isAutomaticReconnect()).isFalse(); // we reconnect ourselves, with a NEW token
    }

    @Test
    void everyReconnectAsksForAFreshToken() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenReturn(mock(IMqttToken.class));
        connection.connect();
        connection.connect();   // what the reconnect timer does after EMQX dropped an expired token

        var options = ArgumentCaptor.forClass(MqttConnectionOptions.class);
        verify(paho, times(2)).connect(options.capture());
        assertThat(new String(options.getAllValues().get(0).getPassword())).isEqualTo("token-1");
        assertThat(new String(options.getAllValues().get(1).getPassword())).isEqualTo("token-2");
    }

    @Test
    void publishFailsClearlyWhenNotConnected() throws Exception {
        when(paho.isConnected()).thenReturn(false);
        assertThatThrownBy(() -> connection.publish("devices/d/commands", "{}"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void receivedMessagesAreHandedToTheHandler() {
        connection.messageArrived("devices/esp32-01/telemetry", new MqttMessage("{\"t\":21}".getBytes()));
        assertThat(handled).extracting(com.gucardev.emqxlogtomqtt.mqtt.MqttMessage::topic)
                .containsExactly("devices/esp32-01/telemetry");
        assertThat(handled).extracting(com.gucardev.emqxlogtomqtt.mqtt.MqttMessage::payload)
                .containsExactly("{\"t\":21}");
    }

    @Test
    void aFailingHandlerDoesNotBreakTheConnectionCallback() {
        var failing = new MqttConnection(tokens, (uri, id) -> paho, m -> { throw new RuntimeException("boom"); }, "tcp://x");
        failing.messageArrived("devices/esp32-01/status", new MqttMessage("online".getBytes()));   // must not throw
    }
}
