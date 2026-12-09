package com.gucardev.emqxlogtomqtt.mqttauth;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.emqxlogtomqtt.device.DeviceAuthenticationService;
import com.gucardev.emqxlogtomqtt.security.ApiSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.DeviceAuthenticationProvider;
import com.gucardev.emqxlogtomqtt.security.InternalSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.SecurityConfig;
import com.gucardev.emqxlogtomqtt.security.TestSecurityBeans;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest({MqttAuthController.class, InternalSecretFilterTest.Probe.class})
@Import({InternalSecurityConfig.class, ApiSecurityConfig.class, SecurityConfig.class, DeviceAuthenticationProvider.class,
        TestSecurityBeans.class, InternalSecretFilterTest.Probe.class})
@TestPropertySource(properties = "app.emqx.auth-secret=test-secret")
class InternalSecretFilterTest {

    /** Reads the context from inside the request, where a stray servlet filter would have written to it. */
    @RestController
    static class Probe {
        @GetMapping("/")
        String authorities() {
            return String.valueOf(SecurityContextHolder.getContext().getAuthentication().getAuthorities());
        }
    }

    @Autowired
    MockMvc mvc;

    @MockitoBean
    DeviceAuthenticationService devices;

    @Test
    void aBlankConfiguredSecretFailsFast() {
        assertThatThrownBy(() -> new InternalSecretFilter("")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.emqx.auth-secret");
        assertThatThrownBy(() -> new InternalSecretFilter("   ")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.emqx.auth-secret");
    }

    @Test
    void anEmptyOrBlankSecretHeaderIs401AndNeverReachesTheDeviceTable() throws Exception {
        for (String header : new String[] {"", "   "}) {
            mvc.perform(post("/internal/mqtt/auth").header("x-emqx-secret", header)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"clientid\":\"esp32-01\",\"password\":\"pw\"}"))
                    .andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(devices);
    }

    @Test
    void theSecretOpensNothingOutsideTheInternalChain() throws Exception {
        // The filter is not a servlet filter for every request: on other chains the valid secret changes nothing.
        mvc.perform(get("/").header("x-emqx-secret", "test-secret"))
                .andExpect(status().isOk())
                .andExpect(content().string("[ROLE_ANONYMOUS]"));
        mvc.perform(get("/api/anything").header("x-emqx-secret", "test-secret"))
                .andExpect(status().isUnauthorized());
    }
}
