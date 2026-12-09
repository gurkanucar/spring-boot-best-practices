package com.gucardev.modularmonolithlookup.shared;

/** One entry of a problem's {@code errors[]}: which field, a stable code, a message for people. */
public record FieldProblem(String field, String code, String message) {
}
