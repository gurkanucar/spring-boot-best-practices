package com.gucardev.jsonrulesengine.web;

import com.gucardev.jsonrulesengine.rules.CompiledRule;
import com.gucardev.jsonrulesengine.rules.RuleEngine;
import com.gucardev.jsonrulesengine.rules.RuleEvaluationException;
import com.gucardev.jsonrulesengine.rules.ValidationResult;
import com.gucardev.jsonrulesengine.rules.Values;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
class RulesController {

    private final RuleEngine engine;

    RulesController(RuleEngine engine) {
        this.engine = engine;
    }

    /** Checks a rule without evaluating it: always 200, {@code valid} says whether it can be used. */
    @PostMapping("/api/rule-validations")
    ValidationResult validate(@Valid @RequestBody RuleRequests.Validation request) {
        return engine.validate(request.rule(), RuleRequests.Schema.toRuleSchema(request.schema()));
    }

    /** One record: 422 {@code RULE_INVALID} for an invalid rule, 422 {@code EVALUATION_FAILED} past the budget. */
    @PostMapping("/api/rule-evaluations")
    RuleRequests.EvaluationResult evaluate(@Valid @RequestBody RuleRequests.Evaluation request) {
        CompiledRule rule = engine.compile(request.rule(), RuleRequests.Schema.toRuleSchema(request.schema()));
        Object result = rule.evaluate(request.data());
        return new RuleRequests.EvaluationResult(Values.toJson(result), Values.truthy(result), rule.warnings());
    }

    /**
     * Compiles the rule once and evaluates it for each record. A record that fails (over the step budget) gets an
     * {@code error}; the others still get their result. An invalid rule fails the whole request (422).
     */
    @PostMapping("/api/rule-evaluations/batch")
    RuleRequests.BatchResult evaluateBatch(@Valid @RequestBody RuleRequests.Batch request) {
        if (request.records().size() > engine.limits().maxBatchSize()) {
            throw new BatchTooLargeException(engine.limits().maxBatchSize());
        }
        CompiledRule rule = engine.compile(request.rule(), RuleRequests.Schema.toRuleSchema(request.schema()));
        List<RuleRequests.RecordResult> results = new ArrayList<>(request.records().size());
        int matched = 0;
        int failed = 0;
        for (int i = 0; i < request.records().size(); i++) {
            JsonNode record = request.records().get(i);
            try {
                Object result = rule.evaluate(record);
                boolean matches = Values.truthy(result);
                matched += matches ? 1 : 0;
                results.add(new RuleRequests.RecordResult(i, Values.toJson(result), matches, null));
            } catch (RuleEvaluationException e) {
                failed++;
                results.add(new RuleRequests.RecordResult(i, null, null,
                        new RuleRequests.RecordError(e.code(), e.getMessage())));
            }
        }
        return new RuleRequests.BatchResult(results.size(), matched, failed, results, rule.warnings());
    }
}
