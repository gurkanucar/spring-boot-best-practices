package com.gucardev.swaggeropenapidocs.error;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

// The documented shape of every error body (RFC 9457 + three extension members). Responses are
// built as ProblemDetail; this record exists for the OpenAPI schema and the documented examples.
@Schema(name = "ProblemResponse", description = "RFC 9457 problem details, application/problem+json")
public record ProblemResponse(
        @Schema(description = "Stable URN of the problem type", example = "urn:swagger-openapi-docs:problem:product-not-found")
                String type,
        @Schema(description = "Short summary for people", example = "Product not found") String title,
        @Schema(description = "HTTP status", example = "404") int status,
        @Schema(description = "Explanation of this occurrence, for people", example = "No product with id 42")
                String detail,
        @Schema(description = "Path of the request", example = "/api/products/42") String instance,
        @Schema(description = "Stable machine-readable code; rely on this, not on texts", example = "PRODUCT_NOT_FOUND")
                String code,
        @Schema(description = "Request id (X-Request-Id); quote it when reporting a problem",
                        example = "3f6c2a1e-8b4d-4f7a-9c2e-1d5b6a7c8e90")
                String traceId,
        @Schema(description = "Invalid fields; only for field errors") List<FieldErrorItem> errors) {

    @Schema(name = "FieldErrorItem", description = "One invalid field")
    public record FieldErrorItem(
            @Schema(description = "Path of the field or parameter", example = "price") String field,
            @Schema(description = "REQUIRED, TOO_LONG, TOO_SHORT, OUT_OF_RANGE, INVALID_FORMAT or INVALID_TYPE",
                            example = "OUT_OF_RANGE")
                    String code,
            @Schema(description = "Explanation for people", example = "must be greater than 0") String message) {
    }
}
