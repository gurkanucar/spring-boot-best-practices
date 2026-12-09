package com.gucardev.swaggeropenapidocs.error;

import java.util.Collection;

// A small, fixed set of codes for errors[].code, so clients can react per field without parsing
// messages. Bean Validation constraint names are mapped onto it.
public final class FieldErrorCodes {

    public static final String REQUIRED = "REQUIRED";
    public static final String TOO_LONG = "TOO_LONG";
    public static final String TOO_SHORT = "TOO_SHORT";
    public static final String OUT_OF_RANGE = "OUT_OF_RANGE";
    public static final String INVALID_FORMAT = "INVALID_FORMAT";
    public static final String INVALID_TYPE = "INVALID_TYPE";

    private FieldErrorCodes() {
    }

    /**
     * @param constraint the constraint's simple name, e.g. {@code NotBlank}
     * @param rejected   the rejected value
     * @param min        {@code @Size}'s min (only used for {@code Size}), or 0
     */
    public static String of(String constraint, Object rejected, int min) {
        if (constraint == null) {
            return INVALID_FORMAT;
        }
        return switch (constraint) {
            case "NotNull", "NotBlank", "NotEmpty" -> REQUIRED;
            case "Size", "Length" -> length(rejected) < min ? TOO_SHORT : TOO_LONG;
            case "Min", "Max", "DecimalMin", "DecimalMax", "Positive", "PositiveOrZero", "Negative",
                 "NegativeOrZero", "Range", "Past", "PastOrPresent", "Future", "FutureOrPresent" -> OUT_OF_RANGE;
            default -> INVALID_FORMAT;
        };
    }

    private static int length(Object value) {
        if (value instanceof CharSequence text) {
            return text.length();
        }
        if (value instanceof Collection<?> collection) {
            return collection.size();
        }
        return Integer.MAX_VALUE;
    }
}
