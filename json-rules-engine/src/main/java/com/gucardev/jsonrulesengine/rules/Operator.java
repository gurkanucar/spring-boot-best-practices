package com.gucardev.jsonrulesengine.rules;

import java.util.Arrays;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The supported JsonLogic operators and how many arguments each takes. */
enum Operator {
    VAR("var", 0, 2),
    EQ("==", 2, 2), NE("!=", 2, 2), STRICT_EQ("===", 2, 2), STRICT_NE("!==", 2, 2),
    /** Three arguments: "between", {@code a < b < c}. */
    LT("<", 2, 3), LE("<=", 2, 3), GT(">", 2, 2), GE(">=", 2, 2),
    NOT("!", 1, 1), TRUTHY("!!", 1, 1), AND("and", 1, -1), OR("or", 1, -1), IF("if", 1, -1),
    IN("in", 2, 2),
    PLUS("+", 1, -1), MINUS("-", 1, 2), TIMES("*", 1, -1), DIVIDE("/", 2, 2), MODULO("%", 2, 2),
    MIN("min", 0, -1), MAX("max", 0, -1), CAT("cat", 0, -1),
    /** The second argument is evaluated once per element, with the element as the data. */
    MAP("map", 2, 2), FILTER("filter", 2, 2), SOME("some", 2, 2), ALL("all", 2, 2), NONE("none", 2, 2);

    private static final Map<String, Operator> BY_SYMBOL = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(o -> o.symbol, Function.identity()));

    final String symbol;
    final int minArgs;
    /** -1: no upper limit. */
    final int maxArgs;

    Operator(String symbol, int minArgs, int maxArgs) {
        this.symbol = symbol;
        this.minArgs = minArgs;
        this.maxArgs = maxArgs;
    }

    static Operator of(String symbol) {
        return BY_SYMBOL.get(symbol);
    }

    boolean accepts(int args) {
        return args >= minArgs && (maxArgs < 0 || args <= maxArgs);
    }

    boolean iterates() {
        return this == MAP || this == FILTER || this == SOME || this == ALL || this == NONE;
    }

    String arity() {
        return maxArgs < 0 ? "at least " + minArgs : minArgs == maxArgs ? String.valueOf(minArgs)
                : minArgs + " to " + maxArgs;
    }
}
