package com.gucardev.jsonrulesengine.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * JsonLogic values and their JavaScript semantics. A value is {@code null}, {@link Boolean}, {@link Double} (all
 * numbers, as in JavaScript), {@link String}, {@code List<Object>} or {@code Map<String, Object>}.
 */
public final class Values {

    /** The prefix JavaScript's {@code parseFloat} reads: "12px" is 12. */
    private static final Pattern FLOAT_PREFIX =
            Pattern.compile("^[+-]?(?:Infinity|(?:\\d++(?:\\.\\d*+)?|\\.\\d++)(?:[eE][+-]?\\d++)?)");
    private static final Pattern NUMBER = Pattern.compile("[+-]?(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?");
    /** Integers up to 2^53 are exact in a double; written without a fraction. */
    private static final double EXACT = 9_007_199_254_740_992d;

    private Values() {
    }

    /** JsonLogic truthiness: {@code 0}, NaN, {@code ""}, {@code []}, {@code null} and {@code false} are false. */
    public static boolean truthy(Object value) {
        return switch (value) {
            case null -> false;
            case Boolean b -> b;
            case Double d -> d != 0 && !d.isNaN();
            case String s -> !s.isEmpty();
            case List<?> list -> !list.isEmpty();
            default -> true;
        };
    }

    /** JavaScript {@code Number(value)}: NaN when it is not a number. */
    public static double toNumber(Object value) {
        return switch (value) {
            case null -> 0;
            case Boolean b -> b ? 1 : 0;
            case Double d -> d;
            case String s -> {
                String text = s.strip();
                yield text.isEmpty() ? 0 : NUMBER.matcher(text).matches() ? Double.parseDouble(text) : Double.NaN;
            }
            case List<?> list -> toNumber(text(list));
            default -> Double.NaN;
        };
    }

    /**
     * JavaScript {@code parseFloat(value)}, which json-logic-js uses for {@code +} and {@code *}: the leading number
     * of the text ("12px" is 12); NaN for null, booleans and text that does not start with a number.
     */
    public static double parseFloat(Object value) {
        if (value instanceof Double d) {
            return d;
        }
        java.util.regex.Matcher m = FLOAT_PREFIX.matcher(text(value).stripLeading());
        if (!m.find()) {
            return Double.NaN;
        }
        String prefix = m.group();
        if (prefix.endsWith("Infinity")) {
            return prefix.startsWith("-") ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        }
        return Double.parseDouble(prefix);
    }

    /**
     * The length of {@link #text}, without building it; counting stops once it passes {@code limit}, so a list
     * holding the same long string a thousand times costs only what is counted.
     */
    static long textLength(Object value, long limit) {
        if (!(value instanceof List<?> list)) {
            return value instanceof String s ? s.length() : text(value).length();
        }
        long length = Math.max(0, list.size() - 1L); // the commas
        for (Object element : list) {
            if (length > limit) {
                break;
            }
            length += element == null ? 0 : textLength(element, limit - length);
        }
        return length;
    }

    /**
     * Roughly the size of the value as JSON: one per value, plus the characters of strings and keys; counting stops
     * once it passes {@code limit}.
     */
    static long size(Object value, long limit) {
        return switch (value) {
            case String s -> 1L + s.length();
            case List<?> list -> {
                long size = 1;
                for (Object element : list) {
                    if (size > limit) {
                        break;
                    }
                    size += size(element, limit - size);
                }
                yield size;
            }
            case Map<?, ?> map -> {
                long size = 1;
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    if (size > limit) {
                        break;
                    }
                    size += String.valueOf(e.getKey()).length() + size(e.getValue(), limit - size);
                }
                yield size;
            }
            case null, default -> 1;
        };
    }

    /** {@code haystack.contains(needle)} in linear time (Knuth-Morris-Pratt); {@code indexOf} can be quadratic. */
    static boolean contains(String haystack, String needle) {
        if (needle.isEmpty()) {
            return true;
        }
        int[] fallback = new int[needle.length()];
        for (int i = 1, k = 0; i < needle.length(); i++) {
            while (k > 0 && needle.charAt(i) != needle.charAt(k)) {
                k = fallback[k - 1];
            }
            if (needle.charAt(i) == needle.charAt(k)) {
                k++;
            }
            fallback[i] = k;
        }
        for (int i = 0, k = 0; i < haystack.length(); i++) {
            while (k > 0 && haystack.charAt(i) != needle.charAt(k)) {
                k = fallback[k - 1];
            }
            if (haystack.charAt(i) == needle.charAt(k) && ++k == needle.length()) {
                return true;
            }
        }
        return false;
    }

    /** JavaScript {@code ==}. */
    public static boolean looseEquals(Object a, Object b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a instanceof Boolean) {
            return looseEquals(toNumber(a), b);
        }
        if (b instanceof Boolean) {
            return looseEquals(a, toNumber(b));
        }
        if (a instanceof Double x && b instanceof Double y) {
            return x.doubleValue() == y.doubleValue();
        }
        if (a instanceof String x && b instanceof String y) {
            return x.equals(y);
        }
        if (a instanceof Double && b instanceof String || a instanceof String && b instanceof Double) {
            return toNumber(a) == toNumber(b);
        }
        boolean aContainer = a instanceof List || a instanceof Map;
        boolean bContainer = b instanceof List || b instanceof Map;
        if (aContainer && bContainer) {
            return a == b; // by reference, as in JavaScript
        }
        return aContainer ? looseEquals(text(a), b) : looseEquals(a, text(b));
    }

    /** JavaScript {@code ===}. */
    public static boolean strictEquals(Object a, Object b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a instanceof Double x && b instanceof Double y) {
            return x.doubleValue() == y.doubleValue();
        }
        if (a instanceof String || a instanceof Boolean) {
            return a.equals(b);
        }
        return a == b;
    }

    /**
     * JavaScript relational comparison: two strings by character code, anything else as numbers. {@code null} when
     * the values cannot be ordered (a NaN is involved): then every {@code <}, {@code <=}... is false.
     */
    public static Integer compare(Object a, Object b) {
        Object x = a instanceof List || a instanceof Map ? text(a) : a;
        Object y = b instanceof List || b instanceof Map ? text(b) : b;
        if (x instanceof String s && y instanceof String t) {
            return Integer.signum(s.compareTo(t));
        }
        double m = toNumber(x);
        double n = toNumber(y);
        if (Double.isNaN(m) || Double.isNaN(n)) {
            return null;
        }
        return m < n ? -1 : m > n ? 1 : 0;
    }

    /** JavaScript {@code String(value)}: {@code 1} not {@code 1.0}, lists joined with commas. */
    public static String text(Object value) {
        return switch (value) {
            case null -> "null";
            case Double d -> number(d);
            case List<?> list -> {
                StringJoiner joined = new StringJoiner(",");
                list.forEach(e -> joined.add(e == null ? "" : text(e)));
                yield joined.toString();
            }
            case Map<?, ?> map -> "[object Object]";
            default -> value.toString();
        };
    }

    private static String number(double d) {
        if (Double.isNaN(d)) {
            return "NaN";
        }
        if (Double.isInfinite(d)) {
            return d > 0 ? "Infinity" : "-Infinity";
        }
        if (d == Math.rint(d) && Math.abs(d) < EXACT) {
            return Long.toString((long) d);
        }
        BigDecimal decimal = BigDecimal.valueOf(d).stripTrailingZeros();
        double magnitude = Math.abs(d);
        if (magnitude < 1e21 && magnitude >= 1e-6) {
            return decimal.toPlainString();
        }
        // JavaScript switches to exponent form outside [1e-6, 1e21): 1e+21, 1.5e-7
        String digits = decimal.unscaledValue().abs().toString();
        int exponent = digits.length() - 1 - decimal.scale();
        return (d < 0 ? "-" : "") + digits.charAt(0) + (digits.length() > 1 ? "." + digits.substring(1) : "")
                + "e" + (exponent >= 0 ? "+" : "") + exponent;
    }

    /** JSON → value. Recursion is bounded by Jackson's nesting limit (500) for data, by max-depth for rules. */
    public static Object fromJson(JsonNode json) {
        if (json == null || json.isNull() || json.isMissingNode()) {
            return null;
        }
        if (json.isBoolean()) {
            return json.booleanValue();
        }
        if (json.isNumber()) {
            return json.doubleValue();
        }
        if (json.isString()) {
            return json.stringValue();
        }
        if (json.isArray()) {
            List<Object> list = new ArrayList<>(json.size());
            json.values().forEach(e -> list.add(fromJson(e)));
            return list;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        json.properties().forEach(e -> map.put(e.getKey(), fromJson(e.getValue())));
        return map;
    }

    /** Value → JSON. NaN and infinities become {@code null}: JSON has no such numbers. */
    public static JsonNode toJson(Object value) {
        JsonNodeFactory nodes = JsonNodeFactory.instance;
        return switch (value) {
            case null -> nodes.nullNode();
            case Boolean b -> nodes.booleanNode(b);
            case Double d when !Double.isFinite(d) -> nodes.nullNode();
            case Double d when d == Math.rint(d) && Math.abs(d) < EXACT -> nodes.numberNode((long) d.doubleValue());
            case Double d -> nodes.numberNode(d);
            case String s -> nodes.stringNode(s);
            case List<?> list -> {
                ArrayNode array = nodes.arrayNode();
                list.forEach(e -> array.add(toJson(e)));
                yield array;
            }
            case Map<?, ?> map -> {
                ObjectNode object = nodes.objectNode();
                map.forEach((k, v) -> object.set(String.valueOf(k), toJson(v)));
                yield object;
            }
            default -> nodes.stringNode(value.toString());
        };
    }
}
