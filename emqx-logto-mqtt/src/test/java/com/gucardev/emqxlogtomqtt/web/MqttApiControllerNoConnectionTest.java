package com.gucardev.emqxlogtomqtt.web;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.emqxlogtomqtt.mqtt.MessageBuffer;
import com.gucardev.emqxlogtomqtt.security.ApiSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.SecurityConfig;
import com.gucardev.emqxlogtomqtt.security.TestSecurityBeans;
import com.gucardev.emqxlogtomqtt.status.DeviceStatusTracker;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

/** No MqttConnection bean at all, as with app.mqtt.enabled=false: the controller still loads. */
@WebMvcTest(MqttApiController.class)
@Import({ApiSecurityConfig.class, SecurityConfig.class, TestSecurityBeans.class})
class MqttApiControllerNoConnectionTest {

    static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    MessageBuffer buffer;

    @MockitoBean
    DeviceStatusTracker tracker;

    @Test
    void aCommandIs503WithoutAConnectionBean() throws Exception {
        mvc.perform(post("/api/mqtt/commands/esp32-01").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"payload\":\"x\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void messagesStillWork() throws Exception {
        when(buffer.latest()).thenReturn(List.of());
        mvc.perform(get("/api/mqtt/messages").with(jwt().authorities(ADMIN))).andExpect(status().isOk());
    }
}
