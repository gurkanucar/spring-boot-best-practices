package com.gucardev.fileoperationsio.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * The size limit is enforced by the servlet container's multipart parsing, which MockMvc skips,
 * so this test sends a real HTTP request.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:files-size-test",
        "file-storage.max-file-size=1KB"
})
class UploadSizeLimitTest {

    @TempDir
    static Path storageDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("file-storage.directory", storageDir::toString);
    }

    @LocalServerPort
    int port;

    @Test
    void fileOverTheLimitIsRejected() {
        byte[] large = new byte[2048];
        Arrays.fill(large, (byte) 'a');
        var body = new LinkedMultiValueMap<String, Object>();
        body.add("file", new ByteArrayResource(large) {
            @Override
            public String getFilename() {
                return "large.txt";
            }
        });

        HttpClientErrorException error = catchThrowableOfType(HttpClientErrorException.class, () ->
                RestClient.create("http://localhost:" + port).post().uri("/api/files")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .body(body)
                        .retrieve()
                        .toBodilessEntity());

        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(storageDir).isEmptyDirectory();
    }

    /**
     * Far past the limit: after rejecting the upload Tomcat must read ("swallow") the rest of the body
     * before it can answer on the same connection. Past server.tomcat.max-swallow-size it closes the
     * connection instead, and the client sees a reset rather than this 413.
     */
    @Test
    void fileFarOverTheLimitGetsTheProblemNotAReset() throws Exception {
        String boundary = "b0undary";
        byte[] head = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"big.txt\"\r\n"
                + "Content-Type: text/plain\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] body = new byte[head.length + FIVE_MB + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        Arrays.fill(body, head.length, head.length + FIVE_MB, (byte) 'a');
        System.arraycopy(tail, 0, body, head.length + FIVE_MB, tail.length);

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/files"))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(response.body()).contains("\"status\":413");
        assertThat(storageDir).isEmptyDirectory();
    }

    private static final int FIVE_MB = 5 * 1024 * 1024;
}
