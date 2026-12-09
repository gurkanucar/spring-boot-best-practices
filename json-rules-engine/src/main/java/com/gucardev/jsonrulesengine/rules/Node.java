package com.gucardev.jsonrulesengine.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A compiled rule: an immutable tree, safe to evaluate from many threads at once. Its depth is at most
 * {@code max-depth}, which bounds the recursion here.
 */
sealed interface Node {

    Object evaluate(Object data, Evaluation work);

    /** A constant: a number, string, boolean, null, or an object that is not an operator call. */
    record Literal(Object value) implements Node {

        @Override
        public Object evaluate(Object data, Evaluation work) {
            return value;
        }
    }

    /** A JSON array in a rule: its elements are evaluated. */
    record ListNode(List<Node> elements) implements Node {

        @Override
        public Object evaluate(Object data, Evaluation work) {
            work.charge(elements.size());
            List<Object> values = new ArrayList<>(elements.size());
            for (Node element : elements) {
                values.add(element.evaluate(data, work));
            }
            return values;
        }
    }

    record Call(Operator operator, List<Node> args) implements Node {

        @Override
        public Object evaluate(Object data, Evaluation work) {
            work.step();
            return switch (operator) {
                // lazy: only the arguments that decide the result are evaluated
                case AND -> {
                    Object value = null;
                    for (Node arg : args) {
                        value = arg.evaluate(data, work);
                        if (!Values.truthy(value)) {
                            yield value;
                        }
                    }
                    yield value;
                }
                case OR -> {
                    Object value = null;
                    for (Node arg : args) {
                        value = arg.evaluate(data, work);
                        if (Values.truthy(value)) {
                            yield value;
                        }
                    }
                    yield value;
                }
                case IF -> {
                    int i = 0;
                    for (; i + 1 < args.size(); i += 2) {
                        if (Values.truthy(args.get(i).evaluate(data, work))) {
                            yield args.get(i + 1).evaluate(data, work);
                        }
                    }
                    yield i < args.size() ? args.get(i).evaluate(data, work) : null;
                }
                case MAP, FILTER, SOME, ALL, NONE -> iterate(data, work);
                default -> {
                    List<Object> values = new ArrayList<>(args.size());
                    for (Node arg : args) {
                        values.add(arg.evaluate(data, work));
                    }
                    yield Operations.apply(operator, values, data, work);
                }
            };
        }

        private Object iterate(Object data, Evaluation work) {
            List<?> items = args.getFirst().evaluate(data, work) instanceof List<?> list ? list : List.of();
            Node logic = args.get(1);
            List<Object> out = operator == Operator.MAP || operator == Operator.FILTER ? new ArrayList<>() : null;
            for (Object item : items) {
                work.step();
                Object value = logic.evaluate(item, work);
                switch (operator) {
                    case MAP -> out.add(value);
                    case FILTER -> {
                        if (Values.truthy(value)) {
                            out.add(item);
                        }
                    }
                    case SOME -> {
                        if (Values.truthy(value)) {
                            return true;
                        }
                    }
                    case ALL -> {
                        if (!Values.truthy(value)) {
                            return false;
                        }
                    }
                    case NONE -> {
                        if (Values.truthy(value)) {
                            return false;
                        }
                    }
                    default -> throw new IllegalStateException(operator.name());
                }
            }
            return switch (operator) {
                case MAP, FILTER -> {
                    work.charge(out.size());
                    yield out;
                }
                case SOME -> false;
                case ALL -> !items.isEmpty();
                default -> true;
            };
        }
    }

    /** What {@link #read} returns for a path that is not there (JavaScript's {@code undefined}). */
    Object MISSING = new Object() {
        @Override
        public String toString() {
            return "undefined";
        }
    };

    /**
     * Reads a dot path ({@code customer.age}, {@code items.0}) from the data: {@link #MISSING} when the path is not
     * there, {@code null} when it is there and null.
     */
    static Object read(Object data, String path) {
        if (path.isEmpty()) {
            return data;
        }
        Object current = data;
        // indexOf rather than split: a path of 100 000 dots stops at the first missing key, not after splitting
        for (int start = 0; ; ) {
            int dot = path.indexOf('.', start);
            String key = dot < 0 ? path.substring(start) : path.substring(start, dot);
            current = switch (current) {
                case Map<?, ?> map -> map.containsKey(key) ? map.get(key) : MISSING;
                case List<?> list -> {
                    try {
                        int index = Integer.parseInt(key);
                        yield index >= 0 && index < list.size() ? list.get(index) : MISSING;
                    } catch (NumberFormatException e) {
                        yield MISSING;
                    }
                }
                case null, default -> MISSING;
            };
            if (current == MISSING || dot < 0) {
                return current;
            }
            start = dot + 1;
        }
    }
}
