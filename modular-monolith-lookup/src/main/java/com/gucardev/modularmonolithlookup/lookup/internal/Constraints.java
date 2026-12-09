package com.gucardev.modularmonolithlookup.lookup.internal;

import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;

final class Constraints {

    private Constraints() {
    }

    /**
     * Whether {@code e} broke the constraint called {@code name}. Only that one becomes a 409: any other
     * violation is a bug and stays a 500.
     */
    static boolean violated(DataIntegrityViolationException e, String name) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException c
                    && c.getConstraintName() != null
                    && c.getConstraintName().toLowerCase(Locale.ROOT).contains(name)) {
                return true;
            }
        }
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).contains(name);
    }
}
