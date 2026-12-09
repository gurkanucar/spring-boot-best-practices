package com.gucardev.validation.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

// Over real HTTP: MockMvc always knows the body length, so it cannot show the chunked case.
@SpringBootTest(webEnvironment = RANDOM_PORT)
@TestPropertySource(properties = "app.max-body-size=10KB")
class BodySizeFilterIntegrationTest {

    private static final int LIMIT = 10 * 1024;

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void bodyOverTheLimitIs413() throws Exception {
        HttpResponse<String> response = post(HttpRequest.BodyPublishers.ofString(json(LIMIT + 1024)));
        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.body()).contains("\"status\":413");
    }

    @Test
    void bodyWithoutContentLengthIsCountedToo() throws Exception {
        byte[] body = json(LIMIT + 1024).getBytes(StandardCharsets.UTF_8);
        HttpResponse<String> response =
                post(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body)));
        assertThat(response.statusCode()).isEqualTo(413);
    }

    @Test
    void bodyAtTheLimitIsRead() throws Exception {
        String body = json(LIMIT);
        assertThat(body.getBytes(StandardCharsets.UTF_8)).hasSize(LIMIT);
        assertThat(post(HttpRequest.BodyPublishers.ofString(body)).statusCode()).isNotEqualTo(413);
    }

    @Test
    void multipartIsNotWrapped() throws Exception {
        String boundary = "b0undary";
        String body = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.txt\"\r\n"
                + "Content-Type: text/plain\r\n\r\n" + "x".repeat(2 * LIMIT) + "\r\n--" + boundary + "--\r\n";
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(uri())
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isNotEqualTo(413);
    }

    /** A JSON object of exactly {@code bytes} bytes: a fullName padded with spaces after it. */
    private static String json(int bytes) {
        String start = "{\"fullName\":\"Ayse\"";
        return start + " ".repeat(bytes - start.length() - 1) + "}";
    }

    private HttpResponse<String> post(HttpRequest.BodyPublisher body) throws Exception {
        return http.send(HttpRequest.newBuilder(uri()).header("Content-Type", "application/json").POST(body).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private URI uri() {
        return URI.create("http://localhost:" + port + "/api/basic/users");
    }
}
