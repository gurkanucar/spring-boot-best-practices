package com.gucardev.emqxlogtomqtt.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class LogtoJwtAuthenticationConverterTest {

    LogtoJwtAuthenticationConverter converter = new LogtoJwtAuthenticationConverter();

    Jwt jwt(Map<String, Object> claims) {
        // Defaults first, so a test only states the claims it cares about.
        Map<String, Object> all = new HashMap<>(Map.of("sub", "user-1", "scope", ""));
        all.putAll(claims);
        return new Jwt("t", Instant.now(), Instant.now().plusSeconds(60), Map.of("alg", "ES384"), all);
    }

    @Test
    void scopesBecomeScopeAuthoritiesAndRolesBecomeUpperCaseRoles() {
        var auth = converter.convert(jwt(Map.of("scope", "telemetry:read telemetry:publish", "roles", List.of("admin", "user"))));
        assertThat(auth.getAuthorities().stream().map(GrantedAuthority::getAuthority))
                .containsExactlyInAnyOrder("SCOPE_telemetry:read", "SCOPE_telemetry:publish", "ROLE_ADMIN", "ROLE_USER");
        assertThat(auth.getName()).isEqualTo("user-1");
    }

    @Test
    void machineTokenWithoutRolesClaimHasOnlyScopes() {
        var auth = converter.convert(jwt(Map.of("scope", "telemetry:publish")));
        assertThat(auth.getAuthorities().stream().map(GrantedAuthority::getAuthority))
                .containsExactly("SCOPE_telemetry:publish");
    }
}
