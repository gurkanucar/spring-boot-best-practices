package com.gucardev.jsonrulesengine.rules;

import java.util.Arrays;
import java.util.List;

/** The eager operators: their arguments are already evaluated. */
final class Operations {

    private Operations() {
    }

    static Object apply(Operator operator, List<Object> a, Object data, Evaluation work) {
        chargeListsTurnedIntoText(operator, a, work);
        return switch (operator) {
            case VAR -> {
                Object key = a.isEmpty() ? null : a.getFirst();
                String path = key == null ? "" : Values.text(key);
                // the default only for a missing value, as json-logic-js: an explicit null stays null
                Object value = Node.read(data, path);
                yield value != Node.MISSING ? value : a.size() > 1 ? a.get(1) : null;
            }
            case EQ -> Values.looseEquals(a.get(0), a.get(1));
            case NE -> !Values.looseEquals(a.get(0), a.get(1));
            case STRICT_EQ -> Values.strictEquals(a.get(0), a.get(1));
            case STRICT_NE -> !Values.strictEquals(a.get(0), a.get(1));
            case LT -> ordered(a, false);
            case LE -> ordered(a, true);
            // a > b is b < a; Arrays.asList, because a missing field is null
            case GT -> ordered(Arrays.asList(a.get(1), a.get(0)), false);
            case GE -> ordered(Arrays.asList(a.get(1), a.get(0)), true);
            case NOT -> !Values.truthy(a.getFirst());
            case TRUTHY -> Values.truthy(a.getFirst());
            case IN -> switch (a.get(1)) {
                // json-logic-js: an empty haystack is falsy, so nothing is in it
                case String s when s.isEmpty() -> false;
                case String s -> {
                    String needle = Values.text(a.get(0));
                    work.charge(s.length() + (long) needle.length());
                    yield Values.contains(s, needle);
                }
                case List<?> list -> {
                    work.charge(list.size());
                    yield list.stream().anyMatch(e -> Values.strictEquals(e, a.get(0)));
                }
                case null, default -> false;
            };
            // parseFloat, as json-logic-js: "12px" + 1 is 13, null + 1 is NaN
            case PLUS -> a.stream().mapToDouble(Values::parseFloat).sum();
            case MINUS -> a.size() == 1 ? -Values.toNumber(a.getFirst())
                    : Values.toNumber(a.get(0)) - Values.toNumber(a.get(1));
            case TIMES -> a.stream().mapToDouble(Values::parseFloat).reduce(1, (x, y) -> x * y);
            case DIVIDE -> finite(Values.toNumber(a.get(0)) / Values.toNumber(a.get(1)));
            case MODULO -> finite(Values.toNumber(a.get(0)) % Values.toNumber(a.get(1)));
            case MIN -> a.isEmpty() ? null : finite(a.stream().mapToDouble(Values::toNumber).reduce(Math::min)
                    .orElseThrow());
            case MAX -> a.isEmpty() ? null : finite(a.stream().mapToDouble(Values::toNumber).reduce(Math::max)
                    .orElseThrow());
            case CAT -> {
                StringBuilder text = new StringBuilder();
                for (Object value : a) {
                    // Array.prototype.join, as json-logic-js: null is ""; charged before it is built
                    if (value != null) {
                        work.chargeText(value);
                        text.append(Values.text(value));
                    }
                }
                yield text.toString();
            }
            default -> throw new IllegalStateException(operator.name());
        };
    }

    /**
     * Comparisons, arithmetic and {@code var} keys turn list arguments into text ("1,2,3"); that text is charged
     * before it is built. Arguments that are never turned into text are left out.
     */
    private static void chargeListsTurnedIntoText(Operator operator, List<Object> a, Evaluation work) {
        switch (operator) {
            case STRICT_EQ, STRICT_NE, NOT, TRUTHY, CAT -> {
                return;
            }
            default -> {
            }
        }
        for (int i = 0; i < a.size(); i++) {
            boolean neverText = (operator == Operator.IN || operator == Operator.VAR) && i == 1;
            if (!neverText && a.get(i) instanceof List<?>) {
                work.chargeText(a.get(i));
            }
        }
    }

    /** Every pair in order: {@code a < b} or, with three arguments, {@code a < b < c}. */
    private static boolean ordered(List<Object> a, boolean orEqual) {
        for (int i = 0; i + 1 < a.size(); i++) {
            Integer c = Values.compare(a.get(i), a.get(i + 1));
            if (c == null || c > 0 || c == 0 && !orEqual) {
                return false;
            }
        }
        return true;
    }

    /** {@code 1 / 0} is Infinity in JavaScript; JSON cannot carry it, so it is {@code null} here. */
    private static Double finite(double value) {
        return Double.isFinite(value) ? value : null;
    }
}
