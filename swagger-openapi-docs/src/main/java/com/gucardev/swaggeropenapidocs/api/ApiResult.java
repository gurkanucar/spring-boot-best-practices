package com.gucardev.swaggeropenapidocs.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

// Every successful response uses this shape: {"data": ..., "meta": ...}. The HTTP status already
// says whether the call worked, so there is no success flag or message; errors are RFC 9457
// problems instead (see GlobalExceptionHandler). meta carries pagination on lists and at most one
// notice (see Notice); it is absent when it has nothing to say, and null fields
// are dropped by spring.jackson.default-property-inclusion.
//
// Named ApiResult rather than ApiResponse because Swagger's @ApiResponse/@ApiResponses
// annotations hold those simple names; importing both is a compile error.
public record ApiResult<T>(
        @Schema(description = "The resource, or the list of resources") T data,
        @Schema(description = "Pagination (lists) and/or one notice; absent when empty") ResponseMeta meta) {

    public static <T> ApiResult<T> of(T data) {
        return new ApiResult<>(data, null);
    }

    public static <T> ApiResult<T> of(T data, Notice notice) {
        return new ApiResult<>(data, ResponseMeta.notice(notice));
    }

    public static <T> ApiResult<List<T>> page(List<T> data, ResponseMeta meta) {
        return new ApiResult<>(data, meta);
    }
}
