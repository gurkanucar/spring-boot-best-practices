package com.gucardev.emqxlogtomqtt.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Client;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.emqxlogtomqtt.security.ApiSecurityConfig;
import com.gucardev.emqxlogtomqtt.security.SecurityConfig;
import com.gucardev.emqxlogtomqtt.security.TestSecurityBeans;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(MqttTokenController.class)
@Import({ApiSecurityConfig.class, SecurityConfig.class, TestSecurityBeans.class})
class MqttTokenControllerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void notSignedInIsSentToLogto() throws Exception {
        mvc.perform(get("/mqtt/token")).andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/oauth2/authorization/logto"));
    }

    @Test
    void signedInGetsItsOwnMqttTokenAndUsername() throws Exception {
        mvc.perform(tokenRequest(Instant.now().plusSeconds(600)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("user-1"))
                .andExpect(jsonPath("$.token").value("the-mqtt-token"))
                .andExpect(jsonPath("$.url").value("ws://localhost:8084/mqtt"));
    }

    @Test
    void anExpiredTokenIs401() throws Exception {
        mvc.perform(tokenRequest(Instant.now().minusSeconds(60))).andExpect(status().isUnauthorized());
    }

    @Test
    void aTokenAboutToExpireIs401() throws Exception {
        mvc.perform(tokenRequest(Instant.now().plusSeconds(10))).andExpect(status().isUnauthorized());
    }

    private static MockHttpServletRequestBuilder tokenRequest(Instant expiresAt) {
        var token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "the-mqtt-token",
                expiresAt.minusSeconds(3600), expiresAt);
        return get("/mqtt/token")
                .with(oauth2Login().attributes(a -> a.put("sub", "user-1")))
                .with(oauth2Client("logto").accessToken(token));
    }
}
