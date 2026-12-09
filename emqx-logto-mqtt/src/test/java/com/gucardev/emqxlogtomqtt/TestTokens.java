package com.gucardev.emqxlogtomqtt;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** A stand-in for Logto: serves a JWKS over HTTP and signs access tokens like Logto does (ES384). */
final class TestTokens {

    static final String ISSUER = "http://localhost:3011/oidc";
    static final String MQTT_AUDIENCE = "mqtt://emqx";

    private final ECKey key;
    private final HttpServer jwksServer;

    TestTokens() throws Exception {
        key = new ECKeyGenerator(Curve.P_384).keyID("test-key").generate();
        jwksServer = HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 0);
        byte[] body = new JWKSet(key.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
        jwksServer.createContext("/oidc/jwks", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        jwksServer.start();
    }

    int jwksPort() {
        return jwksServer.getAddress().getPort();
    }

    /** A token like Logto's; `acl` is optional (null: the claims script did not run). */
    String token(String subject, String audience, long expiresInSeconds, List<Map<String, String>> acl) throws Exception {
        var claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER).subject(subject).audience(audience)
                .issueTime(new Date()).expirationTime(new Date(System.currentTimeMillis() + expiresInSeconds * 1000));
        if (acl != null) {
            claims.claim("acl", acl);
        }
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(key.getKeyID()).build(), claims.build());
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    void stop() {
        jwksServer.stop(0);
    }
}
