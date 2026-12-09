package com.gucardev.modularmonolithlookup.lookup.internal;

import java.time.Instant;
import java.util.List;

public record LookupView(String code, String name, String parentCode, List<AttributeDefinition> attributes,
                         long itemCount, Instant createdAt, Instant updatedAt) {
}
