package com.gucardev.emqxlogtomqtt.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.mqttv5.client.IMqttAsyncClient;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Deterministic: the scheduler is a mock that records what is scheduled; nothing runs on its own. */
class MqttConnectionReconnectTest {

    IMqttAsyncClient paho = mock(IMqttAsyncClient.class);
    ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    List<Long> delays = new ArrayList<>();
    List<ScheduledFuture<?>> futures = new ArrayList<>();
    MqttTokenSource tokens = new MqttTokenSource() {
        public String token() { return "token"; }
        public String clientId() { return "svc-id"; }
    };
    MqttConnection connection = new MqttConnection(tokens, (uri, id) -> paho, m -> { }, "tcp://x", scheduler);

    @BeforeEach
    void recordSchedules() {
        doAnswer(inv -> {
            delays.add(inv.getArgument(1));
            ScheduledFuture<?> future = mock(ScheduledFuture.class);
            futures.add(future);
            return future;
        }).when(scheduler).schedule(any(Runnable.class), anyLong(), any(TimeUnit.class));
    }

    /** Scheduled attempts that were not cancelled, i.e. that would still run. */
    long pending() {
        return futures.stream().filter(f -> {
            try {
                verify(f, never()).cancel(false);
                return true;
            } catch (AssertionError e) {
                return false;
            }
        }).count();
    }

    @Test
    void anAttemptWhileAlreadyConnectedDoesNotConnectAgain() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenReturn(mock(IMqttToken.class));
        connection.connect();   // the first attempt: creates the client and connects
        when(paho.isConnected()).thenReturn(true);
        connection.connectOrRetry();
        verify(paho, times(1)).connect(any(MqttConnectionOptions.class));   // still only the first
        assertThat(delays).isEmpty();
    }

    @Test
    void aFailedConnectLeavesExactlyOneRetryPending() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenThrow(new MqttException(32103));
        connection.connectOrRetry();
        assertThat(delays).containsExactly(1L);
        assertThat(pending()).isEqualTo(1);
    }

    @Test
    void disconnectedWhileARetryIsPendingCancelsTheEarlierOne() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenThrow(new MqttException(32103));
        connection.connectOrRetry();
        connection.disconnected(mock(MqttDisconnectResponse.class));

        assertThat(futures).hasSize(2);
        verify(futures.get(0)).cancel(false);
        assertThat(pending()).isEqualTo(1);
    }

    @Test
    void backoffGrowsAndASuccessResetsItToOneSecond() throws Exception {
        IMqttToken ok = mock(IMqttToken.class);
        when(paho.connect(any(MqttConnectionOptions.class)))
                .thenThrow(new MqttException(32103))
                .thenThrow(new MqttException(32103))
                .thenReturn(ok)
                .thenThrow(new MqttException(32103));
        connection.connectOrRetry();   // fails: retry in 1 s
        connection.connectOrRetry();   // fails: retry in 2 s
        connection.connectOrRetry();   // succeeds: delay back to 1 s
        connection.connectOrRetry();   // fails again
        assertThat(delays).containsExactly(1L, 2L, 1L);
    }

    @Test
    void pahoSayingAlreadyConnectedCountsAsSuccess() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenThrow(new MqttException(32100));
        connection.connectOrRetry();
        assertThat(delays).isEmpty();
    }

    @Test
    void theConnectTimeoutMatchesTheWait() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenReturn(mock(IMqttToken.class));
        connection.connect();
        var options = ArgumentCaptor.forClass(MqttConnectionOptions.class);
        verify(paho).connect(options.capture());
        assertThat(options.getValue().getConnectionTimeout()).isEqualTo(10);
    }

    @Test
    void connectCompleteSubscribesToTelemetryAndStatusWithQos1() throws Exception {
        when(paho.connect(any(MqttConnectionOptions.class))).thenReturn(mock(IMqttToken.class));
        connection.connect();   // creates the client the callback subscribes with

        connection.connectComplete(false, "x");

        verify(paho).subscribe("devices/+/telemetry", 1);
        verify(paho).subscribe("devices/+/status", 1);
    }
}
