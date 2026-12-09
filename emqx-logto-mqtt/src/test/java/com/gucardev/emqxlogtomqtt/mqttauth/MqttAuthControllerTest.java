package com.gucardev.emqxlogtomqtt.mqttauth;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.emqxlogtomqtt.device.DeviceAuthenticationService;
import com.gucardev.emqxlogtomqtt.device.DevicePrincipal;
import com.gucardev.emqxlogtomqtt.security.ApiSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.DeviceAuthenticationProvider;
import com.gucardev.emqxlogtomqtt.security.InternalSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.SecurityConfig;
import com.gucardev.emqxlogtomqtt.security.TestSecurityBeans;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MqttAuthController.class)
@Import({InternalSecurityConfig.class, ApiSecurityConfig.class, SecurityConfig.class, DeviceAuthenticationProvider.class,
        TestSecurityBeans.class})
@TestPropertySource(properties = "app.emqx.auth-secret=test-secret")
class MqttAuthControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    DeviceAuthenticationService devices;

    static final String BODY = "{\"clientid\":\"esp32-01\",\"password\":\"pw\"}";

    @Test
    void aKnownDeviceIsAllowedWithItsOwnSubtreeOnly() throws Exception {
        when(devices.authenticate("esp32-01", "pw")).thenReturn(Optional.of(new DevicePrincipal("esp32-01", Set.of())));
        mvc.perform(post("/internal/mqtt/auth").header("x-emqx-secret", "test-secret")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("allow"))
                .andExpect(jsonPath("$.is_superuser").value(false))
                .andExpect(jsonPath("$.acl[0].permission").value("allow"))
                .andExpect(jsonPath("$.acl[0].topic").value("devices/${clientid}/#"))
                .andExpect(jsonPath("$.acl[1].permission").value("deny"))
                .andExpect(jsonPath("$.acl[1].topic").value("#"));
    }

    @Test
    void anUnknownDeviceOrWrongPasswordIsDeniedWith200() throws Exception {
        when(devices.authenticate("esp32-01", "pw")).thenReturn(Optional.empty());
        mvc.perform(post("/internal/mqtt/auth").header("x-emqx-secret", "test-secret")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("deny"));
    }

    @Test
    void aBodyWithoutAPasswordIsDeniedNotAnError() throws Exception {
        mvc.perform(post("/internal/mqtt/auth").header("x-emqx-secret", "test-secret")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"clientid\":\"esp32-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("deny"));
    }

    @Test
    void noSecretOrAWrongSecretIs401() throws Exception {
        mvc.perform(post("/internal/mqtt/auth").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/mqtt/auth").header("x-emqx-secret", "nope")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aLogtoBearerTokenIsNotAReplacementForTheSecret() throws Exception {
        mvc.perform(post("/internal/mqtt/auth").with(jwt())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                // jwt() puts an already-authenticated token into the test security context, so the chain
                // answers 403 (authenticated but without ROLE_EMQX) instead of 401. Still a hard rejection;
                // the controller must never be reached.
                .andExpect(status().isForbidden());
        verifyNoInteractions(devices);
    }
}
