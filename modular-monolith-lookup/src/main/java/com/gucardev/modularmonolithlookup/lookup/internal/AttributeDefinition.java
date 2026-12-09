package com.gucardev.modularmonolithlookup.lookup.internal;

/** An extra attribute the items of a lookup may (or, when {@code required}, must) carry. */
public record AttributeDefinition(String name, String label, AttributeType type, boolean required) {
}
