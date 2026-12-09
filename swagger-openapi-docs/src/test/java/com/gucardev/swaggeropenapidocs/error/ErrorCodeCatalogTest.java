package com.gucardev.swaggeropenapidocs.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// The catalogue is the contract clients code against: every code must be complete.
class ErrorCodeCatalogTest {

    @Test
    void everyCodeIsComplete() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.title()).as(code.name()).isNotBlank();
            assertThat(code.detail()).as(code.name()).isNotBlank();
            assertThat(code.status().isError()).as(code.name()).isTrue();
            assertThat(code.type()).as(code.name()).startsWith("urn:swagger-openapi-docs:problem:");
        }
    }

    @Test
    void typeIsTheKebabCaseCode() {
        assertThat(ErrorCode.PRODUCT_NOT_FOUND.type())
                .isEqualTo("urn:swagger-openapi-docs:problem:product-not-found");
    }
}
