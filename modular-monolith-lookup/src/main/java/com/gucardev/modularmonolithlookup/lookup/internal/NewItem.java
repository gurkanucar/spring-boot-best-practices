package com.gucardev.modularmonolithlookup.lookup.internal;

import tools.jackson.databind.JsonNode;

/** {@code attributes} is a JSON object checked against the lookup's schema; null = none. */
public record NewItem(String value, String label, String parentValue, Integer sortOrder, JsonNode attributes) {
}
