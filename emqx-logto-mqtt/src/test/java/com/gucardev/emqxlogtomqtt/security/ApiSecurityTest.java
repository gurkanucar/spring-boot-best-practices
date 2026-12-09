package com.gucardev.emqxlogtomqtt.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Users, services and devices all arrive as a Logto JWT; there is no other way into /api/**. */
@WebMvcTest(ApiSecurityTest.Probe.class)
@Import({ApiSecurityConfig.class, SecurityConfig.class, TestSecurityBeans.class, ApiSecurityTest.Probe.class})
class ApiSecurityTest {

    @RestController
    static class Probe {
        @GetMapping("/api/probe")
        String probe(Authentication authentication) {
            return authentication.getName();
        }

        @GetMapping("/api/admin-probe")
        @PreAuthorize("hasRole('ADMIN')")
        String admin() {
            return "ok";
        }

        @GetMapping("/api/device-probe")
        @PreAuthorize("hasAuthority('SCOPE_device')")
        String device() {
            return "ok";
        }
    }

    static final SimpleGrantedAuthority DEVICE = new SimpleGrantedAuthority("SCOPE_device");
    static final SimpleGrantedAuthority PUBLISH = new SimpleGrantedAuthority("SCOPE_telemetry:publish");

    @Autowired
    MockMvc mvc;

    @Test
    void noCredentialsIs401WithAChallengeNotARedirect() throws Exception {
        mvc.perform(get("/api/probe")).andExpect(status().isUnauthorized());
    }

    @Test
    void basicIsNoLongerAnAcceptedScheme() throws Exception {
        // base64("device-client-01:pw"): must be a plain 401, not authenticated by anything.
        mvc.perform(get("/api/probe").header("Authorization", "Basic ZGV2aWNlLWNsaWVudC0wMTpwdw=="))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aDeviceTokenReachesTheApiAndItsNameIsTheSubject() throws Exception {
        mvc.perform(get("/api/probe").with(jwt().jwt(j -> j.subject("device-client-01")).authorities(DEVICE)))
                .andExpect(status().isOk())
                .andExpect(content().string("device-client-01"));
    }

    @Test
    void anM2mTokenWithoutTheDeviceScopeIsAuthenticatedButNotADevice() throws Exception {
        var service = jwt().jwt(j -> j.subject("service-client")).authorities(PUBLISH);
        mvc.perform(get("/api/probe").with(service)).andExpect(status().isOk());
        mvc.perform(get("/api/device-probe").with(service)).andExpect(status().isForbidden());
    }

    @Test
    void theAdminRoleReachesTheAdminEndpointButTheDeviceScopeDoesNot() throws Exception {
        mvc.perform(get("/api/admin-probe").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin-probe").with(jwt().authorities(DEVICE))).andExpect(status().isForbidden());
    }
}
