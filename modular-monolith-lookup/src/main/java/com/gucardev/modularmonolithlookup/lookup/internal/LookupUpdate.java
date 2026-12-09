package com.gucardev.modularmonolithlookup.lookup.internal;

import java.util.List;

/** Full replace of what may change: the name and the attribute schema ({@code null} = no attributes). */
public record LookupUpdate(String name, List<AttributeDefinition> attributes) {
}
