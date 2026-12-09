package com.gucardev.emqxlogtomqtt;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttCallback;
import org.eclipse.paho.mqttv5.client.MqttClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.Testcontainers;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * Runs the real EMQX with the compose file's own emqx.conf (only the JWKS URL points at a fake Logto)
 * and checks what a broker really enforces: the JWT authenticator and the "acl" claim.
 */
class EmqxIntegrationTest {

    private static final List<Map<String, String>> OWN_TOPICS = List.of(
            Map.of("permission", "allow", "action", "all", "topic", "users/${username}/#"),
            Map.of("permission", "deny", "action", "all", "topic", "#"));
    private static final List<Map<String, String>> SERVICE_ACL = List.of(
            Map.of("permission", "allow", "action", "subscribe", "topic", "devices/+/telemetry"),
            Map.of("permission", "allow", "action", "subscribe", "topic", "devices/+/status"),
            Map.of("permission", "allow", "action", "publish", "topic", "devices/+/commands"),
            Map.of("permission", "deny", "action", "all", "topic", "#"));
    private static final List<Map<String, String>> DEVICE_ACL = List.of(
            Map.of("permission", "allow", "action", "all", "topic", "devices/${username}/#"),
            Map.of("permission", "deny", "action", "all", "topic", "#"));

    private static final long WAIT_SECONDS = 5;

    private static final TestTokens TOKENS;
    private static final GenericContainer<?> EMQX;

    static {
        try {
            TOKENS = new TestTokens();
            Testcontainers.exposeHostPorts(TOKENS.jwksPort());
            // The real file, so the test breaks when the compose config does; only the JWKS host differs.
            String conf = Files.readString(Path.of("docker/emqx/emqx.conf"), StandardCharsets.UTF_8);
            String patched = conf.replace("http://logto:3001/oidc/jwks",
                    "http://host.testcontainers.internal:" + TOKENS.jwksPort() + "/oidc/jwks");
            assertThat(patched).as("the JWKS URL in emqx.conf was not found").isNotEqualTo(conf);
            Path file = Files.createTempFile("emqx-test", ".conf");
            file.toFile().deleteOnExit();
            Files.writeString(file, patched, StandardCharsets.UTF_8);
            EMQX = new GenericContainer<>("emqx/emqx:5.8.7")
                    .withExposedPorts(1883)
                    .withCopyFileToContainer(MountableFile.forHostPath(file), "/opt/emqx/etc/emqx.conf")
                    .waitingFor(Wait.forListeningPort());
            EMQX.start();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @AfterAll
    static void stopAll() {
        TOKENS.stop();
        EMQX.stop();
    }

    // ---------------------------------------------------------------- tests

    @Test
    void aUserCanUseItsOwnTopicsAndNothingElse() throws Exception {
        var inbox = new LinkedBlockingQueue<String>();
        var user = connect("user-1", TOKENS.token("user-1", TestTokens.MQTT_AUDIENCE, 300, OWN_TOPICS), inbox);
        assertThat(user).isNotNull();
        try {
            assertThat(subscribe(user, "users/user-1/#")).isTrue();
            publish(user, "users/user-1/note", "hello");
            assertThat(inbox.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("users/user-1/note=hello");

            assertThat(subscribe(user, "users/user-2/#")).isFalse();
            assertThat(subscribe(user, "devices/+/telemetry")).isFalse();
        } finally {
            close(user);
        }
    }

    @Test
    void aTokenWithoutAnAclClaimConnectsButCanDoNothing() throws Exception {
        var user = connect("user-3", TOKENS.token("user-3", TestTokens.MQTT_AUDIENCE, 300, null),
                new LinkedBlockingQueue<>());
        assertThat(user).isNotNull();
        try {
            assertThat(subscribe(user, "users/user-3/#")).isFalse();
            assertThat(subscribe(user, "#")).isFalse();
        } finally {
            close(user);
        }
    }

    @Test
    void tokensThatShouldNotWorkAreRefused() throws Exception {
        var wrongAudience = TOKENS.token("user-4", "http://localhost:8103/api", 300, OWN_TOPICS);
        assertThat(connect("user-4", wrongAudience, new LinkedBlockingQueue<>())).isNull();

        var expired = TOKENS.token("user-4", TestTokens.MQTT_AUDIENCE, -60, OWN_TOPICS);
        assertThat(connect("user-4", expired, new LinkedBlockingQueue<>())).isNull();

        var valid = TOKENS.token("user-4", TestTokens.MQTT_AUDIENCE, 300, OWN_TOPICS);
        assertThat(connect("someone-else", valid, new LinkedBlockingQueue<>())).isNull();

        assertThat(connect("user-4", "not-a-jwt", new LinkedBlockingQueue<>())).isNull();
    }

    @Test
    void aServiceReadsTelemetryAndStatusAndSendsCommands() throws Exception {
        var service = connect("svc-1", TOKENS.token("svc-1", TestTokens.MQTT_AUDIENCE, 300, SERVICE_ACL),
                new LinkedBlockingQueue<>());
        var deviceInbox = new LinkedBlockingQueue<String>();
        var device = connect("dev-it-1", TOKENS.token("dev-it-1", TestTokens.MQTT_AUDIENCE, 300, DEVICE_ACL), deviceInbox);
        assertThat(service).isNotNull();
        assertThat(device).isNotNull();
        try {
            assertThat(subscribe(service, "devices/+/telemetry")).isTrue();
            assertThat(subscribe(service, "devices/+/status")).isTrue();
            assertThat(subscribe(service, "devices/+/commands")).isFalse();

            assertThat(subscribe(device, "devices/dev-it-1/commands")).isTrue();
            publish(service, "devices/dev-it-1/commands", "reboot");
            assertThat(deviceInbox.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("devices/dev-it-1/commands=reboot");
        } finally {
            close(service);
            close(device);
        }
    }

    @Test
    void aDeviceTokenReachesOnlyItsOwnSubtree() throws Exception {
        var serviceInbox = new LinkedBlockingQueue<String>();
        var service = connect("svc-2", TOKENS.token("svc-2", TestTokens.MQTT_AUDIENCE, 300, SERVICE_ACL), serviceInbox);
        var deviceInbox = new LinkedBlockingQueue<String>();
        var device = connect("dev-it-1", TOKENS.token("dev-it-1", TestTokens.MQTT_AUDIENCE, 300, DEVICE_ACL), deviceInbox);
        assertThat(service).isNotNull();
        assertThat(device).isNotNull();
        try {
            assertThat(subscribe(service, "devices/+/telemetry")).isTrue();

            assertThat(subscribe(device, "devices/dev-it-1/commands")).isTrue();
            assertThat(subscribe(device, "devices/dev-it-2/commands")).isFalse();
            assertThat(subscribe(device, "devices/#")).isFalse();
            assertThat(subscribe(device, "users/x/#")).isFalse();

            // The refused publish goes first: if it were let through it would arrive before the allowed one.
            publish(device, "devices/dev-it-2/telemetry", "intruder");
            publish(device, "devices/dev-it-1/telemetry", "mine");
            assertThat(serviceInbox.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("devices/dev-it-1/telemetry=mine");
            assertThat(serviceInbox.poll(500, TimeUnit.MILLISECONDS)).isNull();

            publish(service, "devices/dev-it-1/commands", "reboot");
            assertThat(deviceInbox.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("devices/dev-it-1/commands=reboot");
        } finally {
            close(service);
            close(device);
        }
    }

    @Test
    void aDeviceCannotPretendToBeAnotherDevice() throws Exception {
        var tokenOfDevice1 = TOKENS.token("dev-it-1", TestTokens.MQTT_AUDIENCE, 300, DEVICE_ACL);
        assertThat(connect("dev-it-2", tokenOfDevice1, new LinkedBlockingQueue<>())).isNull();
    }

    @Test
    void aDeviceThatDropsWithoutSayingGoodbyeEndsUpOffline() throws Exception {
        var serviceInbox = new LinkedBlockingQueue<String>();
        var service = connect("svc-3", TOKENS.token("svc-3", TestTokens.MQTT_AUDIENCE, 300, SERVICE_ACL), serviceInbox);
        assertThat(service).isNotNull();
        MqttClient late = null;
        try {
            assertThat(subscribe(service, "devices/+/status")).isTrue();

            var device = connectWithWill("dev-it-4",
                    TOKENS.token("dev-it-4", TestTokens.MQTT_AUDIENCE, 300, DEVICE_ACL), "devices/dev-it-4/status");
            assertThat(device).isNotNull();
            var online = new MqttMessage("online".getBytes(StandardCharsets.UTF_8));
            online.setQos(1);
            online.setRetained(true);
            device.publish("devices/dev-it-4/status", online);
            assertThat(serviceInbox.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("devices/dev-it-4/status=online");

            // No DISCONNECT packet: the broker must publish the will.
            device.disconnectForcibly(0, 0, false);
            assertThat(serviceInbox.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("devices/dev-it-4/status=offline");

            // A service that arrives later still learns the state, from the retained will.
            var lateInbox = new LinkedBlockingQueue<String>();
            late = connect("svc-4", TOKENS.token("svc-4", TestTokens.MQTT_AUDIENCE, 300, SERVICE_ACL), lateInbox);
            assertThat(late).isNotNull();
            assertThat(subscribe(late, "devices/+/status")).isTrue();
            assertThat(lateInbox.poll(WAIT_SECONDS, TimeUnit.SECONDS)).isEqualTo("devices/dev-it-4/status=offline");
        } finally {
            close(service);
            close(late);
        }
    }

    @Test
    void emqxClosesTheConnectionWhenTheTokenExpires() throws Exception {
        var token = TOKENS.token("dev-it-5", TestTokens.MQTT_AUDIENCE, 4, DEVICE_ACL);
        var disconnected = new CountDownLatch(1);
        var device = connectNotifying("dev-it-5", token, disconnected);
        assertThat(device).isNotNull();
        try {
            assertThat(disconnected.await(12, TimeUnit.SECONDS))
                    .as("EMQX should close the connection once the token has expired").isTrue();
            assertThat(connect("dev-it-5", token, new LinkedBlockingQueue<>())).isNull();
        } finally {
            close(device);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static String uri() {
        return "tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883);
    }

    private static MqttConnectionOptions options(String username, String password) {
        var options = new MqttConnectionOptions();
        options.setUserName(username);
        options.setPassword(password.getBytes(StandardCharsets.UTF_8));
        options.setAutomaticReconnect(false);
        options.setCleanStart(true);
        options.setConnectionTimeout(10);
        return options;
    }

    /** A connected client, or null when the broker refused the connection. */
    private static MqttClient connect(String username, String password, BlockingQueue<String> inbox) throws MqttException {
        var client = new MqttClient(uri(), username + "-" + UUID.randomUUID(), new MemoryPersistence());
        client.setCallback(new Inbox(inbox, null));
        return open(client, options(username, password));
    }

    private static MqttClient connectNotifying(String username, String password, CountDownLatch disconnected)
            throws MqttException {
        var client = new MqttClient(uri(), username + "-" + UUID.randomUUID(), new MemoryPersistence());
        client.setCallback(new Inbox(new LinkedBlockingQueue<>(), disconnected));
        return open(client, options(username, password));
    }

    private static MqttClient connectWithWill(String clientId, String password, String willTopic) throws MqttException {
        var client = new MqttClient(uri(), clientId, new MemoryPersistence());
        client.setCallback(new Inbox(new LinkedBlockingQueue<>(), null));
        var options = options(clientId, password);
        var will = new MqttMessage("offline".getBytes(StandardCharsets.UTF_8));
        will.setQos(1);
        will.setRetained(true);
        options.setWill(willTopic, will);
        return open(client, options);
    }

    private static MqttClient open(MqttClient client, MqttConnectionOptions options) {
        try {
            client.connect(options);
            return client;
        } catch (MqttException refused) {
            try {
                client.close(true);
            } catch (MqttException ignored) {
                // nothing left to clean up
            }
            return null;
        }
    }

    /** True when the broker granted the subscription (SUBACK reason code below 128). */
    private static boolean subscribe(MqttClient client, String filter) {
        try {
            IMqttToken token = client.subscribe(filter, 1);
            int[] codes = token.getReasonCodes();
            return codes != null && codes.length > 0 && codes[0] < 128;
        } catch (MqttException refused) {
            return false;
        }
    }

    /** QoS 1; a refused publish (PUBACK 135) is seen by the message not arriving. */
    private static void publish(MqttClient client, String topic, String payload) {
        var message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
        message.setQos(1);
        try {
            client.publish(topic, message);
        } catch (MqttException ignored) {
            // asserted through delivery
        }
    }

    private static void close(MqttClient client) {
        if (client == null) {
            return;
        }
        try {
            if (client.isConnected()) {
                client.disconnect();
            }
            client.close(true);
        } catch (MqttException ignored) {
            // best effort
        }
    }

    private record Inbox(BlockingQueue<String> inbox, CountDownLatch disconnected) implements MqttCallback {
        @Override
        public void messageArrived(String topic, MqttMessage message) {
            inbox.add(topic + "=" + new String(message.getPayload(), StandardCharsets.UTF_8));
        }

        @Override
        public void disconnected(MqttDisconnectResponse response) {
            if (disconnected != null) {
                disconnected.countDown();
            }
        }

        @Override
        public void mqttErrorOccurred(MqttException exception) {
            // surfaced through the assertions
        }

        @Override
        public void deliveryComplete(IMqttToken token) {
            // not needed
        }

        @Override
        public void connectComplete(boolean reconnect, String serverURI) {
            // not needed
        }

        @Override
        public void authPacketArrived(int reasonCode, MqttProperties properties) {
            // not needed
        }
    }
}
