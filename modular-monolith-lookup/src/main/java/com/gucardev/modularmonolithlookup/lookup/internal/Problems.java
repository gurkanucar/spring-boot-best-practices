package com.gucardev.modularmonolithlookup.lookup.internal;

import com.gucardev.modularmonolithlookup.shared.ApiException;
import com.gucardev.modularmonolithlookup.shared.FieldProblem;
import java.util.ArrayList;
import java.util.List;

/** Collects every field problem of a request, so the client gets all of them in one response. */
final class Problems {

    private final List<FieldProblem> list = new ArrayList<>();

    void add(String field, String code, String message) {
        list.add(new FieldProblem(field, code, message));
    }

    void addAll(List<FieldProblem> problems) {
        list.addAll(problems);
    }

    List<FieldProblem> list() {
        return list;
    }

    void throwIfAny() {
        if (!list.isEmpty()) {
            throw ApiException.invalid(list);
        }
    }
}
