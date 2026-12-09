package com.gucardev.modularmonolithlookup.lookup.internal;

import tools.jackson.databind.JsonNode;

/** Full replace of everything but the value (which never changes) and the active flag. */
public record ItemUpdate(String label, String parentValue, Integer sortOrder, JsonNode attributes) {
}
