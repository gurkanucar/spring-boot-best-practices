package com.gucardev.emqxlogtomqtt.web;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.emqxlogtomqtt.mqtt.MessageBuffer;
import com.gucardev.emqxlogtomqtt.mqtt.MqttConnection;
import com.gucardev.emqxlogtomqtt.mqtt.MqttMessage;
import com.gucardev.emqxlogtomqtt.security.ApiSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.SecurityConfig;
import com.gucardev.emqxlogtomqtt.security.TestSecurityBeans;
import com.gucardev.emqxlogtomqtt.status.DeviceStatus;
import com.gucardev.emqxlogtomqtt.status.DeviceStatusTracker;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MqttApiController.class)
@Import({ApiSecurityConfig.class, SecurityConfig.class, TestSecurityBeans.class})
class MqttApiControllerTest {

    static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");
    static final SimpleGrantedAuthority READ = new SimpleGrantedAuthority("SCOPE_telemetry:read");
    static final SimpleGrantedAuthority USER = new SimpleGrantedAuthority("ROLE_USER");
    static final SimpleGrantedAuthority COMMANDS = new SimpleGrantedAuthority("SCOPE_commands:write");
    static final SimpleGrantedAuthority PUBLISH = new SimpleGrantedAuthority("SCOPE_telemetry:publish");
    static final SimpleGrantedAuthority DEVICE = new SimpleGrantedAuthority("SCOPE_device");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    MqttConnection connection;

    @MockitoBean
    MessageBuffer buffer;

    @MockitoBean
    DeviceStatusTracker tracker;

    @Test
    void anAdminSendsACommandToADevicesCommandTopic() throws Exception {
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"reboot\"}"))
                .andExpect(status().isAccepted());
        verify(connection).publish("devices/esp32-01/commands", "reboot");
    }

    @Test
    void aDeviceIdThatWouldChangeTheTopicIsRejected() throws Exception {
        mvc.perform(post("/api/mqtt/commands/a%2Fb").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/mqtt/commands/%23").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/mqtt/commands/%2B%2B%2B").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().is4xxClientError());
        // These reach the controller's own regex: too short, and a character outside the allowed set.
        mvc.perform(post("/api/mqtt/commands/ab").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/mqtt/commands/a$b").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isBadRequest());
        // %2F above may already be refused by the Spring Security firewall; either way it is a 4xx and nothing is published.
        verifyNoInteractions(connection);
    }

    @Test
    void aValidIdWithADotIsAccepted() throws Exception {
        mvc.perform(post("/api/mqtt/commands/a.b").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isAccepted());
        verify(connection).publish("devices/a.b/commands", "x");
    }

    @Test
    void aMissingOrNullPayloadIs400AndNothingIsPublished() throws Exception {
        for (String body : new String[]{"{}", "{\"payload\":null}"}) {
            mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(ADMIN))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("not json"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(connection);
    }

    @Test
    void anOverlongPayloadIs400() throws Exception {
        String body = "{\"payload\":\"" + "x".repeat(4097) + "\"}";
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(connection);
    }

    @Test
    void notConnectedIs503()throws Exception {
        doThrow(new IllegalStateException("Not connected")).when(connection).publish("devices/esp32-01/commands", "x");
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void messagesNeedAdminOrTheReadScope() throws Exception {
        when(buffer.latest()).thenReturn(List.of(new MqttMessage("devices/esp32-01/telemetry", "{\"t\":21}", Instant.EPOCH)));
        mvc.perform(get("/api/mqtt/messages").with(jwt().authorities(READ)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].topic").value("devices/esp32-01/telemetry"));
        mvc.perform(get("/api/mqtt/messages").with(jwt().authorities(USER))).andExpect(status().isForbidden());
        mvc.perform(get("/api/mqtt/messages")).andExpect(status().isUnauthorized());
    }

    @Test
    void aServiceWithTheCommandsScopeSendsCommands() throws Exception {
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(COMMANDS))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"reboot\"}"))
                .andExpect(status().isAccepted());
        verify(connection).publish("devices/esp32-01/commands", "reboot");
    }

    @Test
    void aDeviceTokenCannotCommandAnotherDevice() throws Exception {
        mvc.perform(post("/api/mqtt/commands/esp32-02").with(jwt().authorities(DEVICE, PUBLISH))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"reboot\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(connection);
    }

    @Test
    void thePublishScopeAloneIsNotEnoughForCommands() throws Exception {
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(PUBLISH))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(connection);
    }

    @Test
    void commandsWithoutATokenAre401() throws Exception {
        mvc.perform(post("/api/mqtt/commands/esp32-01")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(connection);
    }

    @Test
    void commandsAreForAdminsOnlyNotForUsers() throws Exception {
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(USER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void deviceStatusListsClientIdOnlineAndChangedAtForAdminAndReadScope() throws Exception {
        when(tracker.all()).thenReturn(List.of(new DeviceStatus("device-client-01", true, Instant.EPOCH)));
        for (SimpleGrantedAuthority caller : List.of(ADMIN, READ)) {
            mvc.perform(get("/api/mqtt/devices/status").with(jwt().authorities(caller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].clientId").value("device-client-01"))
                    .andExpect(jsonPath("$[0].online").value(true))
                    .andExpect(jsonPath("$[0].changedAt").exists());
        }
    }

    @Test
    void deviceStatusIs403ForAPlainUserAnd401WhenAnonymous() throws Exception {
        mvc.perform(get("/api/mqtt/devices/status").with(jwt().authorities(USER))).andExpect(status().isForbidden());
        mvc.perform(get("/api/mqtt/devices/status")).andExpect(status().isUnauthorized());
    }
}
