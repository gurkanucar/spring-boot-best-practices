package com.gucardev.swaggeropenapidocs.api;

import java.util.List;
import org.springframework.stereotype.Component;

// A thin web-layer collaborator, not a domain service - controllers depend on it to build
// the envelope that wraps every successful response.
@Component
public class ApiResultFactory {

    public <T> ApiResult<T> ok(T data) {
        return ApiResult.of(data);
    }

    /** {@code notice} may be null: then there is no meta. */
    public <T> ApiResult<T> ok(T data, Notice notice) {
        return ApiResult.of(data, notice);
    }

    public <T> ApiResult<List<T>> page(List<T> content, int page, int size, long totalItems) {
        return ApiResult.page(content, ResponseMeta.page(page, size, totalItems));
    }
}
