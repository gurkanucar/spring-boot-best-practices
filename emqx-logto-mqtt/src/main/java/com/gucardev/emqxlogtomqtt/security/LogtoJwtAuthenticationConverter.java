package com.gucardev.emqxlogtomqtt.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Logto access tokens carry permissions in {@code scope} (the API resource's scopes the user's roles
 * grant) and, through docker/logto/mqtt-claims.js, the role names in {@code roles}. Both become
 * authorities: {@code SCOPE_telemetry:read} and {@code ROLE_ADMIN}. A machine-to-machine token has no
 * {@code roles} claim: it is authorized by scopes only.
 */
public class LogtoJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        String scope = jwt.getClaimAsString("scope");
        if (scope != null) {
            for (String s : scope.split(" ")) {
                if (!s.isBlank()) {
                    authorities.add(new SimpleGrantedAuthority("SCOPE_" + s));
                }
            }
        }
        List<String> roles = jwt.getClaimAsStringList("roles");
        if (roles != null) {
            roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT))));
        }
        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }
}
