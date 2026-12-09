package com.gucardev.jsonrulesengine.rules;

import java.util.List;
import tools.jackson.databind.JsonNode;

/** A rule that passed every check. Immutable: compile it once, evaluate it for any number of records. */
public final class CompiledRule {

    private final Node root;
    private final List<RuleProblem> warnings;
    private final long maxSteps;

    CompiledRule(Node root, List<RuleProblem> warnings, long maxSteps) {
        this.root = root;
        this.warnings = List.copyOf(warnings);
        this.maxSteps = maxSteps;
    }

    /**
     * The rule's value for {@code data}; throws {@link RuleEvaluationException} past the step budget. The value's
     * size counts towards the budget: it goes into a response.
     */
    public Object evaluate(JsonNode data) {
        Evaluation work = new Evaluation(maxSteps);
        Object result = root.evaluate(Values.fromJson(data), work);
        work.chargeResult(result);
        return result;
    }

    /** Whether the value is truthy; the value itself is not returned, so its size is not charged. */
    public boolean matches(JsonNode data) {
        return Values.truthy(root.evaluate(Values.fromJson(data), new Evaluation(maxSteps)));
    }

    public List<RuleProblem> warnings() {
        return warnings;
    }
}
