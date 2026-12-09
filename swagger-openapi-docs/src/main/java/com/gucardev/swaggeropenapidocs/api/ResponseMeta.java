package com.gucardev.swaggeropenapidocs.api;

import io.swagger.v3.oas.annotations.media.Schema;

// Everything about a successful response that is not the resource itself: pagination on lists,
// and at most one notice. Absent members are dropped (default-property-inclusion: non_null),
// and meta itself is absent when it has nothing to say.
@Schema(name = "ResponseMeta", description = "Pagination (lists only) and an optional notice")
public record ResponseMeta(
        @Schema(description = "Page number, starting at 1.", example = "1") Integer page,
        @Schema(description = "Requested page size.", example = "20") Integer size,
        @Schema(description = "Total number of items across all pages.", example = "3") Long totalItems,
        @Schema(description = "Total number of pages.", example = "1") Integer totalPages,
        @Schema(description = "At most one message the client cannot know on its own") Notice notice) {

    public static ResponseMeta page(int page, int size, long totalItems) {
        int totalPages = size == 0 ? 0 : (int) Math.ceil((double) totalItems / size);
        return new ResponseMeta(page, size, totalItems, totalPages, null);
    }

    public static ResponseMeta notice(Notice notice) {
        return notice == null ? null : new ResponseMeta(null, null, null, null, notice);
    }
}
