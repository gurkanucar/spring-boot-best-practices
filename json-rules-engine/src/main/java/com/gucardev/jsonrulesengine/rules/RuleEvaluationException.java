package com.gucardev.jsonrulesengine.rules;

/** One evaluation failed (the rule itself is valid): e.g. {@code STEP_LIMIT}. */
public class RuleEvaluationException extends RuntimeException {

    private final String code;

    public RuleEvaluationException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
