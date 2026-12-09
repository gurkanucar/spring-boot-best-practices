package com.gucardev.modularmonolithlookup.lookup.internal;

import com.gucardev.modularmonolithlookup.shared.FieldProblem;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;

/** Checks item attributes against a lookup's schema and normalises them. */
final class AttributeValues {

    static final int MAX_TEXT = 2_000;
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    /** Normalised values (valid ones only, in schema order) and the problems found. */
    record Checked(Map<String, Object> values, List<FieldProblem> problems) {
    }

    private AttributeValues() {
    }

    /** @param values a JSON object, or null / JSON null for none */
    static Checked check(List<AttributeDefinition> schema, JsonNode values) {
        List<FieldProblem> problems = new ArrayList<>();
        Map<String, Object> normalized = new LinkedHashMap<>();
        if (values != null && !values.isNull() && !values.isObject()) {
            problems.add(new FieldProblem("attributes", "INVALID_TYPE", "Must be a JSON object"));
            return new Checked(normalized, problems);
        }
        Set<String> known = schema.stream().map(AttributeDefinition::name).collect(Collectors.toSet());
        if (values != null && values.isObject()) {
            for (String name : values.propertyNames()) {
                if (!known.contains(name)) {
                    problems.add(new FieldProblem("attributes." + name, "UNKNOWN_FIELD",
                            "Not an attribute of this lookup"));
                }
            }
        }
        for (AttributeDefinition attribute : schema) {
            String field = "attributes." + attribute.name();
            JsonNode value = values == null ? null : values.get(attribute.name());
            if (value == null || value.isNull()) {
                if (attribute.required()) {
                    problems.add(new FieldProblem(field, "REQUIRED", "Required"));
                }
                continue;
            }
            Object checked = checkOne(attribute.type(), value, field, problems);
            if (checked != null) {
                normalized.put(attribute.name(), checked);
            }
        }
        return new Checked(normalized, problems);
    }

    private static Object checkOne(AttributeType type, JsonNode value, String field, List<FieldProblem> problems) {
        switch (type) {
            case TEXT -> {
                if (!value.isString()) {
                    return wrongType(field, "a string", problems);
                }
                if (value.stringValue().length() > MAX_TEXT) {
                    problems.add(new FieldProblem(field, "TOO_LONG", "At most " + MAX_TEXT + " characters"));
                    return null;
                }
                return value.stringValue();
            }
            case NUMBER -> {
                if (!value.isNumber()) {
                    return wrongType(field, "a number", problems);
                }
                if (value.isIntegralNumber() && value.canConvertToLong()) {
                    return value.longValue();
                }
                double d = value.doubleValue();
                return Double.isFinite(d) ? d : wrongType(field, "a finite number", problems);
            }
            case BOOLEAN -> {
                return value.isBoolean() ? value.booleanValue() : wrongType(field, "true or false", problems);
            }
            case DATE -> {
                if (!value.isString() || !DATE.matcher(value.stringValue()).matches()) {
                    return wrongType(field, "a date as yyyy-MM-dd", problems);
                }
                try {
                    LocalDate.parse(value.stringValue());
                    return value.stringValue();
                } catch (DateTimeParseException e) {
                    return wrongType(field, "a real date", problems);
                }
            }
        }
        throw new IllegalStateException(String.valueOf(type));
    }

    private static Object wrongType(String field, String expected, List<FieldProblem> problems) {
        problems.add(new FieldProblem(field, "INVALID_TYPE", "Must be " + expected));
        return null;
    }

    /** Text form of a stored value, used when an attribute changes to {@code TEXT}. */
    static String toText(Object value) {
        return switch (value) {
            case Double d -> BigDecimal.valueOf(d).stripTrailingZeros().toPlainString();
            default -> String.valueOf(value);
        };
    }
}
