package com.gucardev.modularmonolithlookup.lookup;

/** An item as other modules see it. */
public record LookupItemInfo(String value, String label, String parentValue, boolean active) {
}
