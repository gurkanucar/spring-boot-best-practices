package com.gucardev.modularmonolithlookup.lookup.internal;

/** Type of an item attribute. */
public enum AttributeType {
    /** Text up to 2 000 characters. */
    TEXT,
    /** A finite JSON number. */
    NUMBER,
    /** {@code true} / {@code false}. */
    BOOLEAN,
    /** {@code yyyy-MM-dd}, a real calendar date. */
    DATE
}
