package com.gucardev.emqxlogtomqtt.mqtt;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.mqttv5.client.IMqttAsyncClient;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttCallback;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The application's MQTT connection, as a backend service: Logto machine-to-machine token as the MQTT
 * password, the application id as the username. It listens to {@code devices/+/telemetry} and
 * {@code devices/+/status} (what its token's ACL allows) and publishes commands to
 * {@code devices/{id}/commands}.
 *
 * <p>EMQX closes the connection when the token expires. Paho's automatic reconnect would resend the
 * OLD password, so it is off: {@link #connect()} asks the token source again on every attempt, and a
 * failed or lost connection schedules the next attempt with a growing delay (the application starts
 * even when EMQX or Logto are not up yet).
 */
public class MqttConnection implements MqttCallback {

    private static final Logger log = LoggerFactory.getLogger(MqttConnection.class);
    static final String[] FILTERS = {"devices/+/telemetry", "devices/+/status"};
    private static final int REASON_ALREADY_CONNECTED = 32100;   // Paho "client is connected"

    private final MqttTokenSource tokens;
    private final MqttClientFactory clientFactory;
    private final MqttMessageHandler handler;
    private final String brokerUri;
    private final ScheduledExecutorService scheduler;
    private volatile IMqttAsyncClient client;
    private volatile long retryDelaySeconds = 1;
    // The one reconnect attempt that may be waiting; guarded by "this".
    private ScheduledFuture<?> pending;

    public MqttConnection(MqttTokenSource tokens, MqttClientFactory clientFactory, MqttMessageHandler handler, String brokerUri) {
        this(tokens, clientFactory, handler, brokerUri, Executors.newSingleThreadScheduledExecutor());
    }

    /** The scheduler is a parameter so the tests can drive the retries without waiting. */
    MqttConnection(MqttTokenSource tokens, MqttClientFactory clientFactory, MqttMessageHandler handler,
                   String brokerUri, ScheduledExecutorService scheduler) {
        this.tokens = tokens;
        this.clientFactory = clientFactory;
        this.handler = handler;
        this.brokerUri = brokerUri;
        this.scheduler = scheduler;
    }

    /** Connects in the background; never throws and never blocks startup. */
    public void start() {
        scheduler.execute(this::connectOrRetry);
    }

    void connectOrRetry() {
        // A timed-out attempt can still complete in the background; do not start another connect on top of it.
        if (isConnected()) {
            retryDelaySeconds = 1;
            return;
        }
        try {
            connect();
            retryDelaySeconds = 1;
        } catch (MqttException e) {
            if (e.getReasonCode() == REASON_ALREADY_CONNECTED) {
                retryDelaySeconds = 1;   // the earlier attempt got through after all
                return;
            }
            retryLater(e);
        } catch (Exception e) {
            retryLater(e);
        }
    }

    private void retryLater(Exception e) {
        log.warn("MQTT connect failed ({}), retrying in {}s", e.getMessage(), retryDelaySeconds);
        scheduleAttempt(retryDelaySeconds);
        retryDelaySeconds = Math.min(retryDelaySeconds * 2, 60);
    }

    /** Schedules the next attempt; an attempt that is still waiting is cancelled, so at most one is ever pending. */
    private synchronized void scheduleAttempt(long delaySeconds) {
        if (pending != null) {
            pending.cancel(false);
        }
        try {
            pending = scheduler.schedule(this::connectOrRetry, delaySeconds, TimeUnit.SECONDS);
        } catch (RejectedExecutionException e) {
            log.debug("MQTT reconnect not scheduled: shutting down");   // stop() was called
        }
    }

    /** One connection attempt with a fresh token. Package-private for the test. */
    void connect() throws MqttException {
        if (client == null) {
            client = clientFactory.create(brokerUri, tokens.clientId());
            client.setCallback(this);
        }
        var options = new MqttConnectionOptions();
        options.setUserName(tokens.clientId());
        options.setPassword(tokens.token().getBytes(StandardCharsets.UTF_8));
        options.setAutomaticReconnect(false);
        options.setCleanStart(true);
        options.setConnectionTimeout(10);   // seconds; the same as the wait below, so a timed-out attempt really ends
        client.connect(options).waitForCompletion(10_000);
    }

    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    public void publish(String topic, String payload) {
        if (!isConnected()) {
            throw new IllegalStateException("Not connected to the MQTT broker");
        }
        try {
            var message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(1);
            client.publish(topic, message);
        } catch (MqttException e) {
            throw new IllegalStateException("MQTT publish failed: " + e.getMessage(), e);
        }
    }

    // --- MqttCallback -------------------------------------------------------------------------

    @Override
    public void connectComplete(boolean reconnect, String serverURI) {
        try {
            for (String filter : FILTERS) {
                client.subscribe(filter, 1);
            }
            log.info("MQTT connected to {}, subscribed to {}", serverURI, String.join(", ", FILTERS));
        } catch (MqttException e) {
            log.warn("MQTT subscribe failed: {}", e.getMessage());
        }
    }

    @Override
    public void messageArrived(String topic, MqttMessage message) {
        try {
            handler.handle(new com.gucardev.emqxlogtomqtt.mqtt.MqttMessage(topic,
                    new String(message.getPayload(), StandardCharsets.UTF_8), Instant.now()));
        } catch (RuntimeException e) {
            // Whatever the application does with a message must not break the MQTT callback thread.
            log.warn("Handling a message on {} failed: {}", topic, e.toString());
        }
    }

    @Override
    public void disconnected(MqttDisconnectResponse response) {
        // EMQX closes the connection when the token expires; reconnect with a new one.
        log.info("MQTT disconnected ({}), reconnecting", response.getReasonString());
        scheduleAttempt(1);
    }

    @Override
    public void mqttErrorOccurred(MqttException exception) {
        log.warn("MQTT error: {}", exception.getMessage());
    }

    @Override
    public void deliveryComplete(IMqttToken token) {
    }

    @Override
    public void authPacketArrived(int reasonCode, MqttProperties properties) {
    }

    public void stop() {
        scheduler.shutdownNow();
        try {
            if (client != null && client.isConnected()) {
                client.disconnect();
            }
        } catch (MqttException e) {
            log.debug("MQTT disconnect: {}", e.getMessage());
        }
    }
}
