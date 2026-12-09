package com.gucardev.restapidesign.common;

import java.util.List;

/** Slices an already-sorted, already-filtered list the same way for every collection endpoint. */
public final class PageSupport {

    private PageSupport() {
    }

    /** Largest page size a client may ask for; larger is a 400, not a silent clamp. */
    public static final int MAX_SIZE = 100;

    /** page is 0-based; the offset is a long so a huge page is an empty page, not an overflow. */
    public static <T> PageResponse<T> paginate(List<T> items, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be 0 or greater");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_SIZE);
        }
        int fromIndex = (int) Math.min((long) page * size, items.size());
        int toIndex = Math.min(fromIndex + size, items.size());
        return PageResponse.of(items.subList(fromIndex, toIndex), page, size, items.size());
    }
}
