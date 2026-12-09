package com.gucardev.swaggeropenapidocs.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// Bound with @ParameterObject on the controller method: springdoc flattens page/size into
// two separate query parameters instead of documenting this as a single object parameter.
// Pages count from 1, like meta.page in the response.
@Schema(name = "ProductPageRequest", description = "Pagination request, flattened into query parameters.")
public record ProductPageRequest(
        @Schema(description = "Page number, starting at 1.", example = "1", defaultValue = "1", minimum = "1")
                @Min(1)
                Integer page,
        @Schema(description = "Page size.", example = "20", defaultValue = "20", minimum = "1", maximum = "100")
                @Min(1)
                @Max(100)
                Integer size) {

    public int pageOrDefault() {
        return page == null ? 1 : page;
    }

    public int sizeOrDefault() {
        return size == null ? 20 : size;
    }
}
