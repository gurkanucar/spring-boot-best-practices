package com.gucardev.modularmonolithlookup.shared;

import java.util.List;
import org.springframework.data.domain.Page;

/** A page of a list; {@code page} starts at 1. */
public record PageResponse<T>(List<T> content, int page, int size, long totalItems, int totalPages) {

    public static <T> PageResponse<T> of(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber() + 1, page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
