package com.gucardev.emqxlogtomqtt;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * The whole application, started for real on a random port: all security chains, the OAuth2 client
 * registration and the JWT decoder bean wired together. It needs no Logto, no EMQX and no database: the
 * registration uses explicit endpoints and the API decoder is built lazily (Logto is contacted only when
 * the first token is decoded), which this test never does: no request here carries a token, so the
 * decoder itself is not exercised. And {@code app.mqtt.enabled=false} keeps the application from connecting to the broker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "app.mqtt.enabled=false")
class ApplicationContextSmokeTest {

    @LocalServerPort
    int port;

    // Redirects are not followed: the 302 itself is what is asserted.
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void theStartPageIsPublic() throws Exception {
        assertThat(get("/").statusCode()).isEqualTo(200);
    }

    @Test
    void theApiWithoutATokenIs401() throws Exception {
        assertThat(get("/api/demo/admin-only").statusCode()).isEqualTo(401);
    }

    @Test
    void theMqttTokenPageSendsAnonymousUsersToLogto() throws Exception {
        HttpResponse<String> response = get("/mqtt/token");
        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).get().asString().endsWith("/oauth2/authorization/logto");
    }
}
