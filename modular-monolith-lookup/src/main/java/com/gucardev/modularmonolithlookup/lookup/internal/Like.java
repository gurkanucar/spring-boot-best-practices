package com.gucardev.modularmonolithlookup.lookup.internal;

import java.util.Locale;

/** LIKE patterns from user text: {@code %} and {@code _} are matched literally (escape character {@code \}). */
final class Like {

    private Like() {
    }

    /** Lower-case "contains" pattern, or null for no filter. */
    static String contains(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String escaped = text.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
