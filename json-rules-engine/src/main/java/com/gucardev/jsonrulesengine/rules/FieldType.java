package com.gucardev.jsonrulesengine.rules;

/**
 * Type of a schema field. {@code OBJECT} and {@code ANY} accept any path below them; {@code ARRAY} accepts an
 * index below it.
 */
public enum FieldType {
    STRING, NUMBER, BOOLEAN, ARRAY, OBJECT, ANY
}
