package com.gucardev.swaggeropenapidocs.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

// Every error, ours or the framework's, is one RFC 9457 problem with a stable code and the
// request id as traceId.
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
class ErrorResponsesTest {

    private static final String UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Autowired
    private RestTestClient client;

    @BeforeEach
    void resetCatalog() {
        client.post().uri("/api/products/internal/reset").exchange().expectStatus().is2xxSuccessful();
    }

    @Test
    void notFoundIsAProblem() {
        client.get().uri("/api/products/999").header("X-Request-Id", "trace-1").exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().valueEquals("X-Request-Id", "trace-1")
                .expectBody()
                .jsonPath("$.type").isEqualTo("urn:swagger-openapi-docs:problem:product-not-found")
                .jsonPath("$.title").isEqualTo("Product not found")
                .jsonPath("$.status").isEqualTo(404)
                .jsonPath("$.detail").isEqualTo("No product with id 999")
                .jsonPath("$.instance").isEqualTo("/api/products/999")
                .jsonPath("$.code").isEqualTo("PRODUCT_NOT_FOUND")
                .jsonPath("$.traceId").isEqualTo("trace-1")
                .jsonPath("$.errors").doesNotExist()
                .jsonPath("$.success").doesNotExist();
    }

    @Test
    void duplicateSkuIs409() {
        String body = """
                {"sku": "SKU-0001", "name": "Again", "price": 10, "stock": 1}""";
        client.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON).body(body).exchange()
                .expectStatus().isEqualTo(409)
                .expectBody().jsonPath("$.code").isEqualTo("SKU_TAKEN");
    }

    @Test
    void invalidBodyIs422WithFieldErrors() {
        client.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"sku": "", "name": "", "price": -5, "stock": -1}""")
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
                .jsonPath("$.errors[?(@.field=='sku')].code").isEqualTo("REQUIRED")
                .jsonPath("$.errors[?(@.field=='name')].code").isEqualTo("REQUIRED")
                .jsonPath("$.errors[?(@.field=='price')].code").isEqualTo("OUT_OF_RANGE")
                .jsonPath("$.errors[?(@.field=='stock')].code").isEqualTo("OUT_OF_RANGE")
                .jsonPath("$.errors[0].message").isNotEmpty();
    }

    @Test
    void invalidPageIs422() {
        client.get().uri("/api/products?page=0").exchange()
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.code").isEqualTo("VALIDATION_FAILED")
                .jsonPath("$.errors[0].field").isEqualTo("page")
                .jsonPath("$.errors[0].code").isEqualTo("OUT_OF_RANGE");
    }

    @Test
    void malformedJsonIs400() {
        for (String body : new String[] {"{\"sku\":", "{\"sku\":\"S\",\"name\":\"N\",\"price\":\"cheap\",\"stock\":1}"}) {
            client.post().uri("/api/products").contentType(MediaType.APPLICATION_JSON).body(body).exchange()
                    .expectStatus().isBadRequest()
                    .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .expectBody().jsonPath("$.code").isEqualTo("MALFORMED_REQUEST");
        }
    }

    @Test
    void wrongParameterTypeIs400() {
        client.get().uri("/api/products?page=abc").exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.code").isEqualTo("MALFORMED_REQUEST")
                .jsonPath("$.errors[0].field").isEqualTo("page")
                .jsonPath("$.errors[0].code").isEqualTo("INVALID_TYPE");
        client.get().uri("/api/products/abc").exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.code").isEqualTo("MALFORMED_REQUEST");
    }

    @Test
    void frameworkErrorsAreProblems() {
        client.get().uri("/api/nowhere").exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.code").isEqualTo("RESOURCE_NOT_FOUND");
        client.delete().uri("/api/products/1").exchange()
                .expectStatus().isEqualTo(405)
                .expectBody().jsonPath("$.code").isEqualTo("METHOD_NOT_ALLOWED");
        client.post().uri("/api/products").contentType(MediaType.TEXT_PLAIN).body("hello").exchange()
                .expectStatus().isEqualTo(415)
                .expectBody().jsonPath("$.code").isEqualTo("UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void internalErrorDoesNotLeak() {
        String body = new String(client.get().uri("/api/products/exception").exchange()
                .expectStatus().isEqualTo(500)
                .expectBody().jsonPath("$.code").isEqualTo("INTERNAL_ERROR")
                .returnResult().getResponseBody());
        assertThat(body).doesNotContain("Deliberate").doesNotContain("IllegalStateException");
    }

    @Test
    void unsafeRequestIdIsReplaced() {
        for (String unsafe : new String[] {"a b<script>", "x".repeat(65)}) {
            String header = client.get().uri("/api/products/999").header("X-Request-Id", unsafe).exchange()
                    .expectBody().jsonPath("$.traceId").value(id -> assertThat((String) id).matches(UUID))
                    .returnResult().getResponseHeaders().getFirst("X-Request-Id");
            assertThat(header).matches(UUID);
        }
        client.get().uri("/api/products/999").exchange()
                .expectHeader().value("X-Request-Id", id -> assertThat(id).matches(UUID));
    }

    @LocalServerPort
    private int port;

    // Uploads above spring.servlet.multipart.max-file-size are rejected before any controller.
    @Test
    void tooLargeIs413() {
        org.springframework.util.LinkedMultiValueMap<String, Object> form = new org.springframework.util.LinkedMultiValueMap<>();
        form.add("file", new org.springframework.core.io.ByteArrayResource(new byte[2 * 1024 * 1024]) {
            @Override
            public String getFilename() {
                return "big.bin";
            }
        });
        client.post().uri("/api/products").contentType(MediaType.MULTIPART_FORM_DATA).body(form).exchange()
                .expectStatus().isEqualTo(413)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.code").isEqualTo("CONTENT_TOO_LARGE");
    }

    // A query string Tomcat cannot decode is the client's fault, not a 500.
    @Test
    void undecodableQueryIs400() throws Exception {
        // sent over a raw socket: HTTP clients refuse to build such a URL
        try (java.net.Socket socket = new java.net.Socket("localhost", port)) {
            socket.getOutputStream().write(("GET /api/products?x=%zz HTTP/1.1\r\nHost: localhost\r\n"
                    + "Connection: close\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            String response = new String(socket.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertThat(response).startsWith("HTTP/1.1 400").contains("\"code\":\"MALFORMED_REQUEST\"");
        }
    }

    // Errors that never reach a controller end up at /error; that path speaks problem too.
    @Test
    void errorPathIsAProblem() {
        client.get().uri("/error").header("X-Request-Id", "trace-2").exchange()
                .expectStatus().isNotFound()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.code").isEqualTo("RESOURCE_NOT_FOUND")
                .jsonPath("$.traceId").isEqualTo("trace-2")
                .jsonPath("$.timestamp").doesNotExist();
    }
}
