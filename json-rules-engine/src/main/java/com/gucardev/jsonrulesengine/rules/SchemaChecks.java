package com.gucardev.jsonrulesengine.rules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * Checks of an operator call against a {@link RuleSchema}: operators not allowed and unknown fields are errors; a
 * typed field compared with a literal of another type, and a field path the rule computes, are warnings.
 */
final class SchemaChecks {

    private static final Set<Operator> COMPARISONS = Set.of(Operator.EQ, Operator.NE, Operator.STRICT_EQ,
            Operator.STRICT_NE, Operator.LT, Operator.LE, Operator.GT, Operator.GE);
    private static final Pattern INDEX = Pattern.compile("0|[1-9]\\d*");

    private final RuleSchema schema;
    /** The schema's fields as a tree of path segments: a path is looked up in one pass over it. */
    private final FieldTree fields = new FieldTree();

    SchemaChecks(RuleSchema schema) {
        this.schema = schema;
        schema.fields().forEach((path, type) -> {
            FieldTree node = fields;
            for (String segment : path.split("\\.", -1)) {
                node = node.children.computeIfAbsent(segment, k -> new FieldTree());
            }
            node.type = type;
        });
    }

    private static final class FieldTree {
        final Map<String, FieldTree> children = new HashMap<>();
        FieldType type;
    }

    /**
     * @param checkFields false inside map/filter/some/all/none logic, where {@code var} reads the element
     */
    void check(Operator operator, List<JsonNode> args, String path, String argsPath, boolean checkFields,
               List<RuleProblem> problems) {
        if (!schema.allowedOperators().isEmpty() && !schema.allowedOperators().contains(operator.symbol)) {
            problems.add(new RuleProblem(Severity.ERROR, path, "OPERATOR_NOT_ALLOWED",
                    "Operator '" + operator.symbol + "' is not allowed here"));
        }
        if (!checkFields) {
            return;
        }
        if (operator == Operator.VAR && !args.isEmpty()) {
            String field = literalPath(args.getFirst());
            if (field == null) {
                problems.add(new RuleProblem(Severity.WARNING, path, "DYNAMIC_FIELD",
                        "The field path is computed, so it cannot be checked against the schema"));
            } else if (!known(field)) {
                problems.add(new RuleProblem(Severity.ERROR, path, "UNKNOWN_FIELD", "Unknown field '"
                        + (field.length() <= 40 ? field : field.substring(0, 40) + "...") + "'"));
            }
        }
        if (COMPARISONS.contains(operator)) {
            mismatch(schema.fields(), operator, args, argsPath, problems);
        }
    }

    /**
     * Listed exactly, or below a listed OBJECT / ANY, or one index below a listed ARRAY. {@code ""} (the whole
     * record) is always known. One pass over the path, stopping at the first segment the schema does not have.
     */
    boolean known(String path) {
        if (path.isEmpty()) {
            return true;
        }
        FieldTree node = fields;
        for (int start = 0; ; ) {
            int dot = path.indexOf('.', start);
            node = node.children.get(dot < 0 ? path.substring(start) : path.substring(start, dot));
            if (node == null) {
                return false;
            }
            if (dot < 0) {
                return node.type != null;
            }
            if (node.type == FieldType.OBJECT || node.type == FieldType.ANY) {
                return true;
            }
            if (node.type == FieldType.ARRAY && INDEX.matcher(path).region(dot + 1, path.length()).matches()) {
                return true;
            }
            start = dot + 1;
        }
    }

    private static void mismatch(Map<String, FieldType> fields, Operator operator, List<JsonNode> args,
                                 String argsPath, List<RuleProblem> problems) {
        for (JsonNode arg : args) {
            FieldType field = fieldType(fields, arg);
            if (field == null) {
                continue;
            }
            for (JsonNode other : args) {
                FieldType literal = literalType(other);
                if (literal != null && literal != field) {
                    problems.add(new RuleProblem(Severity.WARNING, argsPath, "TYPE_MISMATCH", "'" + operator.symbol
                            + "' compares a " + field + " field with a " + literal + " value"));
                    return;
                }
            }
        }
    }

    /** The type of a {@code {"var": ...}} argument whose field is a STRING, NUMBER or BOOLEAN. */
    private static FieldType fieldType(Map<String, FieldType> fields, JsonNode arg) {
        if (!arg.isObject() || arg.size() != 1 || !arg.has("var")) {
            return null;
        }
        JsonNode key = arg.get("var").isArray() ? arg.get("var").get(0) : arg.get("var");
        String field = key == null ? null : literalPath(key);
        FieldType type = field == null ? null : fields.get(field);
        return type == FieldType.STRING || type == FieldType.NUMBER || type == FieldType.BOOLEAN ? type : null;
    }

    private static FieldType literalType(JsonNode n) {
        return n.isString() ? FieldType.STRING : n.isNumber() ? FieldType.NUMBER
                : n.isBoolean() ? FieldType.BOOLEAN : null;
    }

    /** The field path of a {@code var} key; {@code ""} for null; {@code null} when the rule computes it. */
    private static String literalPath(JsonNode key) {
        if (key.isNull()) {
            return "";
        }
        if (key.isString()) {
            return key.stringValue();
        }
        if (key.isNumber()) {
            return Values.text(key.doubleValue());
        }
        return null;
    }
}
