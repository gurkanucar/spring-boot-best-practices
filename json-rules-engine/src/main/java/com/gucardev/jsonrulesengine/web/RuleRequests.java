package com.gucardev.jsonrulesengine.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.gucardev.jsonrulesengine.rules.FieldType;
import com.gucardev.jsonrulesengine.rules.RuleProblem;
import com.gucardev.jsonrulesengine.rules.RuleSchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** Request and response bodies of the rules API. */
final class RuleRequests {

    private RuleRequests() {
    }

    /** Optional: the fields a rule may read, with their types, and the operators it may use. */
    record Schema(Map<String, @NotNull FieldType> fields, Set<@NotNull String> allowedOperators) {

        static RuleSchema toRuleSchema(Schema schema) {
            return schema == null ? null : new RuleSchema(schema.fields(), schema.allowedOperators());
        }
    }

    // Nulls.SKIP: "rule": null would otherwise arrive as a NullNode, pass @NotNull and be evaluated as the rule null

    record Validation(@JsonSetter(nulls = Nulls.SKIP) @NotNull JsonNode rule, @Valid Schema schema) {
    }

    record Evaluation(@JsonSetter(nulls = Nulls.SKIP) @NotNull JsonNode rule, JsonNode data, @Valid Schema schema) {
    }

    record Batch(@JsonSetter(nulls = Nulls.SKIP) @NotNull JsonNode rule, @NotNull List<JsonNode> records, @Valid Schema schema) {
    }

    record EvaluationResult(JsonNode result, boolean matches, List<RuleProblem> warnings) {
    }

    /** Either {@code result} and {@code matches}, or {@code error}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record RecordResult(int index, JsonNode result, Boolean matches, RecordError error) {
    }

    record RecordError(String code, String message) {
    }

    record BatchResult(int total, int matched, int failed, List<RecordResult> results,
                       List<RuleProblem> warnings) {
    }
}
