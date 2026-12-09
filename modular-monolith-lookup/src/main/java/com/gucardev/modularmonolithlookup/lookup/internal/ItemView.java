package com.gucardev.modularmonolithlookup.lookup.internal;

import java.time.Instant;
import java.util.Map;

public record ItemView(String value, String label, String parentValue, int sortOrder, boolean active,
                       Map<String, Object> attributes, Instant createdAt, Instant updatedAt) {
}
