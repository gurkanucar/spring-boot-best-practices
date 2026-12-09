package com.gucardev.emqxlogtomqtt.mqttauth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Only EMQX may call /internal/**: it sends the shared secret from docker/emqx/emqx.conf. Deliberately not
 * a bean: a Filter bean is also registered as a servlet filter for every request, which would let the
 * secret write ROLE_EMQX into other chains' security contexts. InternalSecurityConfig adds it to its chain only.
 */
public class InternalSecretFilter extends OncePerRequestFilter {

    private final byte[] secret;

    public InternalSecretFilter(String secret) {
        // An empty secret would make an empty header "match": refuse to start rather than run open.
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("app.emqx.auth-secret (EMQX_AUTH_SECRET) must not be blank");
        }
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("x-emqx-secret");
        // Constant-time comparison: the secret must not be guessable byte by byte through response timing.
        if (header != null && !header.isBlank() && MessageDigest.isEqual(secret, header.getBytes(StandardCharsets.UTF_8))) {
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    "emqx", null, List.of(new SimpleGrantedAuthority("ROLE_EMQX"))));
        }
        chain.doFilter(request, response);
    }
}
