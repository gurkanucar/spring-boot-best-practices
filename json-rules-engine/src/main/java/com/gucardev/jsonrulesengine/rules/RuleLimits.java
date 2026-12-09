package com.gucardev.jsonrulesengine.rules;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * What one rule may cost. Rules come from users, so every dimension a rule can grow in has a limit.
 *
 * @param maxRuleLength      characters of the rule's strings, object keys and operator names
 * @param maxNodes           operators, arrays and literal values of the rule together
 * @param maxDepth           nesting of operators, arrays and literal objects; it also bounds the recursion of
 *                           compiling and evaluating, so a hostile rule cannot overflow the stack
 * @param maxEvaluationSteps work of one evaluation: operator calls, iteration steps, and the size of lists and
 *                           strings the rule builds
 * @param maxBatchSize       records in one batch request
 */
@ConfigurationProperties("rules")
public record RuleLimits(@DefaultValue("100000") int maxRuleLength, @DefaultValue("2000") int maxNodes,
                         @DefaultValue("32") int maxDepth, @DefaultValue("100000") long maxEvaluationSteps,
                         @DefaultValue("1000") int maxBatchSize) {

    public static RuleLimits defaults() {
        return new RuleLimits(100_000, 2_000, 32, 100_000, 1_000);
    }
}
