package com.gucardev.emqxlogtomqtt.authz;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.emqxlogtomqtt.security.ApiSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.SecurityConfig;
import com.gucardev.emqxlogtomqtt.security.TestSecurityBeans;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Users, services and devices are all just a JWT: only the subject and the authorities differ. */
@WebMvcTest(DemoController.class)
@Import({ApiSecurityConfig.class, SecurityConfig.class, TestSecurityBeans.class, DemoRecordService.class,
        RecordAccess.class})
class DemoControllerTest {

    static SimpleGrantedAuthority role(String r) { return new SimpleGrantedAuthority("ROLE_" + r); }
    static final SimpleGrantedAuthority PUBLISH = new SimpleGrantedAuthority("SCOPE_telemetry:publish");
    static final SimpleGrantedAuthority DEVICE = new SimpleGrantedAuthority("SCOPE_device");

    @Autowired
    MockMvc mvc;

    /** A Logto machine-to-machine token of a device: subject = client id, scope "device", no roles claim. */
    static RequestPostProcessor device(String clientId, SimpleGrantedAuthority... extra) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>(List.of(DEVICE));
        authorities.addAll(List.of(extra));
        return jwt().jwt(j -> j.subject(clientId)).authorities(authorities.toArray(SimpleGrantedAuthority[]::new));
    }

    static RequestPostProcessor token(String subject, SimpleGrantedAuthority... authorities) {
        return jwt().jwt(j -> j.subject(subject)).authorities(authorities);
    }

    @Test
    void adminOnly() throws Exception {
        mvc.perform(get("/api/demo/admin-only")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/demo/admin-only").with(token("user-1", role("USER")))).andExpect(status().isForbidden());
        mvc.perform(get("/api/demo/admin-only").with(token("admin-1", role("ADMIN")))).andExpect(status().isOk());
    }

    @Test
    void deviceOnly() throws Exception {
        mvc.perform(get("/api/demo/device-only").with(device("device-client-01"))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/device-only").with(token("admin-1", role("ADMIN")))).andExpect(status().isForbidden());
        mvc.perform(get("/api/demo/device-only")).andExpect(status().isUnauthorized());
    }

    @Test
    void userOrDevice() throws Exception {
        mvc.perform(get("/api/demo/user-or-device").with(token("user-1", role("USER")))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/user-or-device").with(device("device-client-01"))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/user-or-device").with(token("service-client", PUBLISH))).andExpect(status().isForbidden());
    }

    @Test
    void scopeIsEnoughForAServiceAndAlsoForADeviceThatCarriesIt() throws Exception {
        mvc.perform(post("/api/demo/publish").with(token("service-client", PUBLISH))).andExpect(status().isOk());
        mvc.perform(post("/api/demo/publish").with(device("device-client-01", PUBLISH))).andExpect(status().isOk());
        mvc.perform(post("/api/demo/publish").with(device("device-client-01"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/demo/publish").with(token("user-1", role("USER")))).andExpect(status().isForbidden());
    }

    @Test
    void aDeviceMayOnlyAskForItself() throws Exception {
        mvc.perform(get("/api/demo/devices/device-client-01/own").with(device("device-client-01"))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/devices/device-client-02/own").with(device("device-client-01"))).andExpect(status().isForbidden());
    }

    @Test
    void adminOrOwnerThroughABeanRule() throws Exception {
        mvc.perform(get("/api/demo/records/r1").with(device("device-client-01"))).andExpect(status().isOk());   // owner
        mvc.perform(get("/api/demo/records/r2").with(device("device-client-01"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/demo/records/r2").with(token("admin-1", role("ADMIN")))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/records/nope").with(token("admin-1", role("ADMIN")))).andExpect(status().isNotFound());
    }

    @Test
    void postAuthorizeChecksTheReturnedObject() throws Exception {
        mvc.perform(get("/api/demo/records/r1/checked").with(device("device-client-01"))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/records/r2/checked").with(device("device-client-01"))).andExpect(status().isForbidden());
        // An unknown id must be a 404, not a SpEL failure on a null returnObject.
        mvc.perform(get("/api/demo/records/nope/checked").with(device("device-client-01"))).andExpect(status().isNotFound());
    }

    @Test
    void theServiceMethodIsProtectedNotJustTheController() throws Exception {
        mvc.perform(get("/api/demo/records").with(token("user-1", role("USER")))).andExpect(status().isOk());
        mvc.perform(get("/api/demo/records").with(token("service-client", PUBLISH))).andExpect(status().isForbidden());
    }
}
