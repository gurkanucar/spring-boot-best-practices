package com.gucardev.swaggeropenapidocs.product;

import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;

// Success bodies are {data, meta}: the HTTP status already says whether it worked, so there is
// no success flag or message; meta only appears on lists, and pages count from 1.
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
class ProductEnvelopeTest {

    private static final int SEEDED = 3;

    @Autowired
    private RestTestClient client;

    @BeforeEach
    void resetCatalog() {
        client.post().uri("/api/products/internal/reset").exchange().expectStatus().is2xxSuccessful();
    }

    @Test
    void singleRecordHasDataAndNoMeta() {
        client.get().uri("/api/products/1").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.id").isEqualTo(1)
                .jsonPath("$.meta").doesNotExist()
                .jsonPath("$.success").doesNotExist()
                .jsonPath("$.message").doesNotExist()
                .jsonPath("$.errorCode").doesNotExist();
    }

    @Test
    void listHasOneBasedPageMeta() {
        client.get().uri("/api/products?page=1&size=2").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.length()").isEqualTo(2)
                .jsonPath("$.meta.page").isEqualTo(1)
                .jsonPath("$.meta.size").isEqualTo(2)
                .jsonPath("$.meta.totalItems").isEqualTo(SEEDED)
                .jsonPath("$.meta.totalPages").isEqualTo(2);
    }

    @Test
    void defaultPageIsOne() {
        client.get().uri("/api/products").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.meta.page").isEqualTo(1)
                .jsonPath("$.meta.size").isEqualTo(20)
                .jsonPath("$.data.length()").isEqualTo(SEEDED);
    }

    @Test
    void pagePastTheEndIsEmpty() {
        client.get().uri("/api/products?page=99").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.length()").isEqualTo(0)
                .jsonPath("$.meta.totalItems").isEqualTo(SEEDED);
    }

    @Test
    void pageAndSizeAreValidated() {
        for (String query : new String[] {"page=0", "size=0", "size=101"}) {
            client.get().uri("/api/products?" + query).exchange()
                    .expectStatus().isEqualTo(422);
        }
    }

    @Test
    void createReturnsTheProductInData() {
        client.post().uri("/api/products")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"sku": "SKU-0042", "name": "Mechanical Keyboard", "price": 1499.90, "stock": 12}""")
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.sku").isEqualTo("SKU-0042")
                .jsonPath("$.message").doesNotExist();
    }

    // meta.notice: one message the client cannot know on its own, on a successful response.
    @Test
    void lowStockCreateCarriesAWarningNotice() {
        client.post().uri("/api/products")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"sku": "SKU-0042", "name": "Mechanical Keyboard", "price": 1499.90, "stock": 2}""")
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.sku").isEqualTo("SKU-0042")
                .jsonPath("$.meta.notice.code").isEqualTo("STOCK_LOW")
                .jsonPath("$.meta.notice.level").isEqualTo("WARNING")
                .jsonPath("$.meta.notice.message").isEqualTo("Only 2 units of SKU-0042 are in stock.")
                .jsonPath("$.meta.notice.field").isEqualTo("stock")
                .jsonPath("$.meta.page").doesNotExist();
    }

    @Test
    void enoughStockHasNoNotice() {
        client.post().uri("/api/products")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"sku": "SKU-0043", "name": "Desk Mat", "price": 99.90, "stock": 5}""")
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.meta").doesNotExist();
    }
}
