package com.gucardev.emqxlogtomqtt.web;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.annotation.RegisteredOAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Gives the signed-in user's page the access token Logto issued for the MQTT API resource (see
 * SecurityConfig: the sign-in request names that resource). The token is the user's own and carries
 * the {@code acl} built from the user's roles; the MQTT username must equal its {@code sub}.
 * It expires after the resource's TTL and is not refreshed (a refresh request names no resource, so the
 * result could be a token EMQX rejects): when it is expired or about to expire this answers 401 and the
 * user signs in again.
 */
@RestController
public class MqttTokenController {

    /** A token that dies right after the page connects is useless: the broker checks it at CONNECT. */
    private static final Duration MIN_REMAINING_LIFETIME = Duration.ofSeconds(30);

    private final String websocketUrl;

    public MqttTokenController(@Value("${app.mqtt.websocket-url:ws://localhost:8084/mqtt}") String websocketUrl) {
        this.websocketUrl = websocketUrl;
    }

    @GetMapping("/mqtt/token")
    public Map<String, String> token(@RegisteredOAuth2AuthorizedClient("logto") OAuth2AuthorizedClient client,
                                     @AuthenticationPrincipal OAuth2User user) {
        Instant expiresAt = client.getAccessToken().getExpiresAt();
        if (expiresAt != null && expiresAt.isBefore(Instant.now().plus(MIN_REMAINING_LIFETIME))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "MQTT token expired, sign in again");
        }
        return Map.of("token", client.getAccessToken().getTokenValue(),
                "username", user.getName(),
                "url", websocketUrl);
    }
}
