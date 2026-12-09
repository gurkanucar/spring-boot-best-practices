package com.gucardev.emqxlogtomqtt.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

/**
 * The real decoder from {@link ApiSecurityConfig#apiJwtDecoder} against a stub OIDC provider that looks like
 * Logto: discovery document plus a JWKS with an EC P-384 key, tokens signed ES384. Every other test uses
 * {@code jwt()}, which skips the decoder, so this is the only place the issuer, audience and
 * {@code typ: at+jwt} checks are enforced.
 */
class ApiJwtDecoderTest {

    static final String AUDIENCE = "http://localhost:8103/api";

    HttpServer server;
    String issuer;
    ECKey key;
    final AtomicInteger discoveryFailuresLeft = new AtomicInteger();
    final AtomicInteger discoveryRequests = new AtomicInteger();

    @BeforeEach
    void startStubProvider() throws Exception {
        key = new ECKeyGenerator(Curve.P_384).keyID("k1").generate();
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        issuer = "http://localhost:" + server.getAddress().getPort() + "/oidc";
        server.createContext("/oidc/.well-known/openid-configuration", exchange -> {
            discoveryRequests.incrementAndGet();
            if (discoveryFailuresLeft.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
                respond(exchange, 500, "{}");
                return;
            }
            respond(exchange, 200, """
                    {"issuer":"%1$s","jwks_uri":"%1$s/jwks","id_token_signing_alg_values_supported":["ES384"]}
                    """.formatted(issuer));
        });
        server.createContext("/oidc/jwks", exchange ->
                respond(exchange, 200, "{\"keys\":[" + key.toPublicJWK().toJSONString() + "]}"));
        server.start();
    }

    @AfterEach
    void stopStubProvider() {
        server.stop(0);
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    JwtDecoder decoder() {
        return new ApiSecurityConfig().apiJwtDecoder(issuer, AUDIENCE);
    }

    String token(String typ, String tokenIssuer, String audience, long expiresInSeconds) throws Exception {
        long now = System.currentTimeMillis();
        var claims = new JWTClaimsSet.Builder()
                .issuer(tokenIssuer)
                .audience(audience)
                .subject("user-1")
                .jwtID(UUID.randomUUID().toString())
                .claim("client_id", "web")
                .claim("scope", "telemetry:read")
                .issueTime(new Date(now - 10_000))
                .expirationTime(new Date(now + expiresInSeconds * 1000))
                .build();
        var header = new JWSHeader.Builder(JWSAlgorithm.ES384).keyID("k1").type(new JOSEObjectType(typ)).build();
        var jwt = new SignedJWT(header, claims);
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    @Test
    void aCorrectAccessTokenIsAccepted() throws Exception {
        // Also proves ES384 is inferred from the JWKS (EC P-384 key) without configuring it.
        Jwt jwt = decoder().decode(token("at+jwt", issuer, AUDIENCE, 60));
        assertThat(jwt.getSubject()).isEqualTo("user-1");
        assertThat(jwt.getClaimAsString("scope")).isEqualTo("telemetry:read");
    }

    @Test
    void aTokenForAnotherApiIsRejected() throws Exception {
        String mqttToken = token("at+jwt", issuer, "mqtt://emqx", 60);
        assertThatThrownBy(() -> decoder().decode(mqttToken)).isInstanceOf(JwtException.class);
    }

    @Test
    void aTokenFromAnotherIssuerIsRejected() throws Exception {
        String foreign = token("at+jwt", "http://evil.test/oidc", AUDIENCE, 60);
        assertThatThrownBy(() -> decoder().decode(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void aTokenTypedJwtIsRejected() throws Exception {
        // e.g. an ID token replayed as an access token
        String idLike = token("JWT", issuer, AUDIENCE, 60);
        assertThatThrownBy(() -> decoder().decode(idLike)).isInstanceOf(JwtException.class);
    }

    @Test
    void anExpiredTokenIsRejected() throws Exception {
        String expired = token("at+jwt", issuer, AUDIENCE, -120);
        assertThatThrownBy(() -> decoder().decode(expired)).isInstanceOf(JwtException.class);
    }

    @Test
    void aFailedFirstDiscoveryIsRetriedNotRememberedForever() throws Exception {
        discoveryFailuresLeft.set(1);
        JwtDecoder decoder = decoder();
        String token = token("at+jwt", issuer, AUDIENCE, 60);

        // Observed for the report: what a caller's first request sees while Logto is unreachable.
        Throwable first = org.assertj.core.api.Assertions.catchThrowable(() -> decoder.decode(token));
        System.out.println("FIRST-DECODE-EXCEPTION: " + first + " | JwtException? " + (first instanceof JwtException)
                + " | hierarchy: " + hierarchy(first));
        assertThat(first).isNotNull();

        assertThat(decoder.decode(token).getSubject()).isEqualTo("user-1");
        assertThat(discoveryRequests.get()).isGreaterThanOrEqualTo(2);
    }

    private static String hierarchy(Throwable t) {
        var sb = new StringBuilder();
        for (Class<?> c = t.getClass(); c != null; c = c.getSuperclass()) {
            sb.append(c.getSimpleName()).append(" > ");
        }
        return sb.toString();
    }
}
