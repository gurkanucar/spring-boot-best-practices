package com.gucardev.jsonrulesengine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class SchemaTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, FieldType> FIELDS = Map.of(
            "age", FieldType.NUMBER, "name", FieldType.STRING, "active", FieldType.BOOLEAN,
            "address.city", FieldType.STRING, "customer", FieldType.OBJECT, "tags", FieldType.ARRAY);

    private final RuleEngine engine = new RuleEngine(RuleLimits.defaults());

    private ValidationResult validate(String rule, Set<String> operators) {
        return engine.validate(JSON.readTree(rule), new RuleSchema(FIELDS, operators));
    }

    private ValidationResult validate(String rule) {
        return validate(rule, Set.of());
    }

    @Test
    void knownFieldsPass() {
        ValidationResult result = validate("""
                {"and": [{">=": [{"var": "age"}, 18]}, {"==": [{"var": "address.city"}, "Izmir"]},
                         {"var": "customer.tier.name"}, {"in": ["vip", {"var": "tags"}]}, {"var": "tags.0"},
                         {"var": ["active", false]}, {"var": ""}]}""");

        assertThat(result.valid()).isTrue();
        assertThat(result.warnings()).isEmpty();
    }

    @Test
    void anUnknownFieldIsAnErrorAtItsPlace() {
        ValidationResult result = validate("""
                {"and": [{">=": [{"var": "agee"}, 18]}, {"var": "address"}, {"var": "tags.x"}]}""");

        assertThat(result.valid()).isFalse();
        assertThat(result.errors()).extracting(RuleProblem::path, RuleProblem::code).containsExactly(
                tuple("/and/0/>=/0", "UNKNOWN_FIELD"), tuple("/and/1", "UNKNOWN_FIELD"),
                tuple("/and/2", "UNKNOWN_FIELD"));
    }

    /** Inside map/filter/some/all/none the data is the element, not the record: not checked. */
    @Test
    void varInsideIterationLogicReadsTheElement() {
        assertThat(validate("""
                {"some": [{"var": "tags"}, {"==": [{"var": "label"}, "vip"]}]}""").valid()).isTrue();
        assertThat(validate("""
                {"some": [{"var": "tagz"}, {"==": [{"var": "label"}, "vip"]}]}""").errors())
                .extracting(RuleProblem::code).containsExactly("UNKNOWN_FIELD");
    }

    @Test
    void onlyAllowedOperatorsMayBeUsed() {
        ValidationResult result = validate("""
                {"and": [{"==": [{"var": "name"}, "x"]}, {"map": [{"var": "tags"}, 1]}]}""",
                Set.of("and", "==", "var"));

        assertThat(result.errors()).extracting(RuleProblem::path, RuleProblem::code)
                .containsExactly(tuple("/and/1", "OPERATOR_NOT_ALLOWED"));
    }

    /** {@code "18"} == 18 is true in JsonLogic, but usually a mistake: a warning, the rule stays valid. */
    @Test
    void aFieldComparedWithALiteralOfAnotherTypeIsAWarning() {
        ValidationResult result = validate("""
                {"or": [{"==": [{"var": "age"}, "18"]}, {"<": [{"var": "name"}, 5]}, {"==": [{"var": "age"}, 18]}]}""");

        assertThat(result.valid()).isTrue();
        assertThat(result.warnings()).extracting(RuleProblem::path, RuleProblem::code).containsExactly(
                tuple("/or/0/==", "TYPE_MISMATCH"), tuple("/or/1/<", "TYPE_MISMATCH"));
    }

    @Test
    void aComputedFieldPathCannotBeCheckedAndIsAWarning() {
        ValidationResult result = validate("""
                {"var": {"cat": ["a", "ge"]}}""");

        assertThat(result.valid()).isTrue();
        assertThat(result.warnings()).extracting(RuleProblem::code).containsExactly("DYNAMIC_FIELD");
    }
}
