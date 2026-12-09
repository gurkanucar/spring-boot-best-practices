package com.gucardev.jsonrulesengine.rules;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Validates and compiles rules. */
@Component
public class RuleEngine {

    private final RuleLimits limits;

    public RuleEngine(RuleLimits limits) {
        this.limits = limits;
    }

    /** Every problem of a rule; {@code schema} may be null. */
    public ValidationResult validate(JsonNode rule, RuleSchema schema) {
        RuleCompiler.Result result = RuleCompiler.compile(rule, schema, limits);
        return new ValidationResult(result.errors().isEmpty(), result.errors(), result.warnings());
    }

    /** A rule to evaluate many times; throws {@link RuleCompilationException} if it has errors. */
    public CompiledRule compile(JsonNode rule, RuleSchema schema) {
        RuleCompiler.Result result = RuleCompiler.compile(rule, schema, limits);
        if (!result.errors().isEmpty()) {
            throw new RuleCompilationException(result.errors());
        }
        return new CompiledRule(result.root(), result.warnings(), limits.maxEvaluationSteps());
    }

    public RuleLimits limits() {
        return limits;
    }
}
