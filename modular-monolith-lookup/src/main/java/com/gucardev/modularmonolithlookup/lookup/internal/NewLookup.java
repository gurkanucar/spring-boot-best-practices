package com.gucardev.modularmonolithlookup.lookup.internal;

import java.util.List;

/** {@code parentCode} may be null; it cannot be changed later. */
public record NewLookup(String code, String name, String parentCode, List<AttributeDefinition> attributes) {
}
