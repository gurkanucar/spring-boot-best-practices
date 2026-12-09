package com.gucardev.excelcsvimport.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** The file size limit is enforced by the container's multipart parsing, which MockMvc skips: a real request. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:upload-limit",
        "spring.servlet.multipart.max-file-size=1KB"})
class UploadLimitTest {

    @LocalServerPort
    int port;

    @Test
    void aFileOverTheLimitIs413() {
        byte[] csv = new byte[4096];
        Arrays.fill(csv, (byte) 'a');
        var body = new LinkedMultiValueMap<String, Object>();
        body.add("file", new ByteArrayResource(csv) {
            @Override
            public String getFilename() {
                return "products.csv";
            }
        });

        HttpClientErrorException error = catchThrowableOfType(HttpClientErrorException.class, () ->
                RestClient.create("http://localhost:" + port).post().uri("/api/products/imports")
                        .contentType(MediaType.MULTIPART_FORM_DATA).body(body).retrieve().toBodilessEntity());

        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        assertThat(error.getResponseBodyAsString()).contains("\"code\":\"FILE_TOO_LARGE\"");
    }
}
