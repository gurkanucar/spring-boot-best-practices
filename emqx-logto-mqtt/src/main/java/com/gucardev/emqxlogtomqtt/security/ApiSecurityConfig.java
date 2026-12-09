package com.gucardev.emqxlogtomqtt.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * {@code /api/**}: callers that are not a browser session. Three kinds of callers, one token type, one
 * set of {@code @PreAuthorize} expressions:
 * <ul>
 *   <li>a person: Logto user access token ({@code Authorization: Bearer}), authorities from scope + roles</li>
 *   <li>a backend service: Logto machine-to-machine token, authorities from scope</li>
 *   <li>a device: Logto machine-to-machine token too (scope {@code device}); its name is the client id</li>
 * </ul>
 * HTTP Basic is not configured on purpose: a Basic header is an unauthenticated request, a plain 401.
 * Chain order: api(2) -> login(3).
 */
@Configuration
@EnableMethodSecurity
public class ApiSecurityConfig {

    @Bean
    @Order(2)
    SecurityFilterChain apiSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/**")
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(new LogtoJwtAuthenticationConverter())))
                // No session, no cookie: every request carries its own credentials, so no CSRF exposure.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /** Keys and algorithm (ES384) come from Logto's discovery document on the first token, not at startup. */
    @Bean
    JwtDecoder apiJwtDecoder(@Value("${app.logto.issuer}") String issuer, @Value("${app.api.audience}") String audience) {
        // NimbusJwtDecoder.withIssuerLocation(..).build() fetches the discovery document immediately, which
        // would make the application (and every web test) depend on Logto running. SupplierJwtDecoder
        // defers that to the first token.
        return new SupplierJwtDecoder(() -> {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withIssuerLocation(issuer).build();
            decoder.setJwtValidator(apiTokenValidator(issuer, audience));
            return decoder;
        });
    }

    /**
     * An RFC 9068 access token (header {@code typ: at+jwt}, which Spring's default validator would
     * reject), from this issuer and for this API. Without the audience check a token Logto issued for
     * another API, e.g. the MQTT one, would be accepted here.
     */
    static OAuth2TokenValidator<Jwt> apiTokenValidator(String issuer, String audience) {
        return JwtValidators.createAtJwtValidator().issuer(issuer).audience(audience).build();
    }
}
