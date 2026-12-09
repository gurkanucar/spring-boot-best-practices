package com.gucardev.emqxlogtomqtt.device;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.DeviceAlreadyExistsException;
import com.gucardev.emqxlogtomqtt.device.DeviceExceptions.InvalidDeviceIdException;
import com.gucardev.emqxlogtomqtt.security.ApiSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.DeviceAuthenticationProvider;
import com.gucardev.emqxlogtomqtt.security.SecurityConfig;
import com.gucardev.emqxlogtomqtt.security.TestSecurityBeans;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({DeviceAdminController.class, DeviceExceptionHandler.class})
@Import({ApiSecurityConfig.class, SecurityConfig.class, DeviceAuthenticationProvider.class, TestSecurityBeans.class})
class DeviceAdminControllerTest {

    static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");
    static final SimpleGrantedAuthority USER = new SimpleGrantedAuthority("ROLE_USER");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    DeviceService deviceService;

    @MockitoBean
    DeviceAuthenticationService deviceAuthentication;

    @Test
    void anAdminRegistersADeviceAndSeesThePasswordOnce() throws Exception {
        var device = new Device();
        device.setClientId("esp32-01");
        device.setPermissions(Set.of("telemetry:publish"));
        when(deviceService.register(eq("esp32-01"), eq(Set.of("telemetry:publish")), any()))
                .thenReturn(new DeviceService.Registered(device, "generated-pw"));

        mvc.perform(post("/api/admin/devices").with(jwt().jwt(j -> j.subject("admin-sub")).authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"esp32-01\",\"permissions\":[\"telemetry:publish\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clientId").value("esp32-01"))
                .andExpect(jsonPath("$.password").value("generated-pw"));
        verify(deviceService).register("esp32-01", Set.of("telemetry:publish"), "admin-sub");
    }

    @Test
    void listNeverContainsAPasswordOrHash() throws Exception {
        var device = new Device();
        device.setClientId("esp32-01");
        device.setPasswordHash("$2a$hash");
        when(deviceService.list()).thenReturn(List.of(device));

        mvc.perform(get("/api/admin/devices").with(jwt().authorities(ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].clientId").value("esp32-01"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$[0].password").doesNotExist());
    }

    @Test
    void disableAndDeleteReturn204() throws Exception {
        mvc.perform(put("/api/admin/devices/esp32-01/enabled").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isNoContent());
        verify(deviceService).setEnabled("esp32-01", false);
        mvc.perform(delete("/api/admin/devices/esp32-01").with(jwt().authorities(ADMIN)))
                .andExpect(status().isNoContent());
        verify(deviceService).delete("esp32-01");
    }

    @Test
    void invalidIdIs400AndDuplicateIs409() throws Exception {
        when(deviceService.register(eq("a:b"), any(), any())).thenThrow(new InvalidDeviceIdException("a:b"));
        when(deviceService.register(eq("dup-01"), any(), any())).thenThrow(new DeviceAlreadyExistsException("dup-01"));
        mvc.perform(post("/api/admin/devices").with(jwt().authorities(ADMIN)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\"a:b\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/devices").with(jwt().authorities(ADMIN)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"clientId\":\"dup-01\"}")).andExpect(status().isConflict());
    }

    @Test
    void aPlainUserAnAnonymousCallerAndADeviceAreRefused() throws Exception {
        mvc.perform(get("/api/admin/devices").with(jwt().authorities(USER))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/devices")).andExpect(status().isUnauthorized());
        when(deviceAuthentication.authenticate("esp32-01", "pw"))
                .thenReturn(Optional.of(new DevicePrincipal("esp32-01", Set.of())));
        mvc.perform(get("/api/admin/devices").with(httpBasic("esp32-01", "pw"))).andExpect(status().isForbidden());
    }
}
