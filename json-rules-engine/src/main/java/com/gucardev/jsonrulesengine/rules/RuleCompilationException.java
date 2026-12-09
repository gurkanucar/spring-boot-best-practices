package com.gucardev.jsonrulesengine.rules;

import java.util.List;

/** The rule is not valid; nothing was evaluated. */
public class RuleCompilationException extends RuntimeException {

    private final List<RuleProblem> errors;

    public RuleCompilationException(List<RuleProblem> errors) {
        super(errors.size() + " error(s) in the rule");
        this.errors = List.copyOf(errors);
    }

    public List<RuleProblem> errors() {
        return errors;
    }
}
