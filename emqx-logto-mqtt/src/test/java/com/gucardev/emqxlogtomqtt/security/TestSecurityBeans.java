package com.gucardev.emqxlogtomqtt.security;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/**
 * A fake "logto" registration so slice tests start without Logto running (application.yaml uses explicit
 * endpoints, but a slice test does not load the OAuth2 client auto-configuration reliably). No JwtDecoder
 * here: ApiSecurityConfig.apiJwtDecoder is lazy and needs no network.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSecurityBeans {

    @Bean
    ClientRegistrationRepository clientRegistrationRepository() {
        return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("logto")
                .clientId("test").clientSecret("test")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("http://localhost:3011/oidc/auth")
                .tokenUri("http://localhost:3011/oidc/token")
                .jwkSetUri("http://localhost:3011/oidc/jwks")
                .userNameAttributeName("sub").scope("openid").build());
    }
}
