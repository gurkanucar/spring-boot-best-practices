package com.gucardev.modularmonolithlookup.lookup;

/** A lookup as other modules see it. {@code parentCode} is null for a top-level lookup. */
public record LookupInfo(String code, String name, String parentCode) {
}
