package com.gucardev.emqxlogtomqtt.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.client.oidc.authentication.OidcIdTokenDecoderFactory;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoderFactory;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Browser sign-in with Logto (OIDC authorization code flow) for the demo page. The authorization
 * request also names the MQTT API resource, so the access token Logto issues is a JWT for EMQX
 * ({@code aud=mqtt://emqx}, with the {@code acl} claim) and {@code /mqtt/token} can hand it to the page.
 * Chain order: api(2) -> login(3).
 */
@Configuration
public class SecurityConfig {

    @Bean
    @Order(3)
    SecurityFilterChain loginSecurityFilterChain(HttpSecurity http, ClientRegistrationRepository registrations,
                                                 OAuth2AuthorizationRequestResolver authorizationRequestResolver) throws Exception {
        var logoutAtLogto = new OidcClientInitiatedLogoutSuccessHandler(registrations);
        logoutAtLogto.setPostLogoutRedirectUri("{baseUrl}/");
        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/index.html", "/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2Login(login -> login.authorizationEndpoint(
                        endpoint -> endpoint.authorizationRequestResolver(authorizationRequestResolver)))
                .logout(logout -> logout.logoutSuccessHandler(logoutAtLogto));
        return http.build();
    }

    @Bean
    OAuth2AuthorizationRequestResolver authorizationRequestResolver(ClientRegistrationRepository registrations,
                                                                    @Value("${app.mqtt.resource}") String mqttResource) {
        var resolver = new DefaultOAuth2AuthorizationRequestResolver(registrations, "/oauth2/authorization");
        resolver.setAuthorizationRequestCustomizer(customizer -> customizer
                .additionalParameters(parameters -> {
                    parameters.put("resource", mqttResource);
                }));
        return resolver;
    }

    /** Logto signs ID tokens with ES384; Spring expects RS256 unless told otherwise. */
    @Bean
    JwtDecoderFactory<ClientRegistration> idTokenDecoderFactory() {
        var factory = new OidcIdTokenDecoderFactory();
        factory.setJwsAlgorithmResolver(registration -> SignatureAlgorithm.ES384);
        return factory;
    }
}
