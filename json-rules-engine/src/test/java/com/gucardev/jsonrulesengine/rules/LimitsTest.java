package com.gucardev.jsonrulesengine.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

class LimitsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** 50 characters, 20 nodes, depth 4, 500 steps. */
    private final RuleEngine engine = new RuleEngine(new RuleLimits(50, 20, 4, 500, 10));

    private ValidationResult validate(JsonNode rule) {
        return engine.validate(rule, null);
    }

    @Test
    void problemsPointAtTheirPlaceInTheRule() {
        ValidationResult result = validate(JSON.readTree("""
                {"and": [{"==": [1]}, {"rnd": [1]}]}"""));

        assertThat(result.valid()).isFalse();
        assertThat(result.errors()).extracting(RuleProblem::path, RuleProblem::code).containsExactly(
                tuple("/and/0/==", "ARITY"), tuple("/and/1", "UNKNOWN_OPERATOR"));
    }

    @Test
    void compilingAnInvalidRuleThrowsWithEveryError() {
        assertThatThrownBy(() -> engine.compile(JSON.readTree("{\"rnd\": 1}"), null))
                .isInstanceOfSatisfying(RuleCompilationException.class,
                        e -> assertThat(e.errors()).extracting(RuleProblem::code).containsExactly("UNKNOWN_OPERATOR"));
    }

    @Test
    void aRuleWithTooMuchTextIsRefused() {
        assertThat(validate(JSON.readTree("{\"cat\": [\"" + "x".repeat(60) + "\"]}")).errors())
                .extracting(RuleProblem::code).containsExactly("TOO_LONG");
    }

    @Test
    void aRuleWithTooManyNodesIsRefused() {
        assertThat(validate(JSON.readTree("{\"+\": [1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20]}")).errors())
                .extracting(RuleProblem::code).containsExactly("TOO_LARGE");
    }

    /** 100 000 levels: operators, arrays and a literal object. The walk stops at max-depth, so no stack overflow. */
    @Test
    void aDeeplyNestedRuleIsRefusedWithoutOverflowingTheStack() {
        JsonNode operators = NODES.numberNode(1);
        JsonNode arrays = NODES.numberNode(1);
        JsonNode literal = NODES.numberNode(1);
        for (int i = 0; i < 100_000; i++) {
            ObjectNode not = NODES.objectNode();
            not.set("!", operators);
            operators = not;
            arrays = NODES.arrayNode().add(arrays);
            ObjectNode object = NODES.objectNode();
            object.set("a", literal);
            object.put("b", 1);
            literal = object;
        }
        for (JsonNode rule : new JsonNode[] {operators, arrays, NODES.objectNode().set("var", NODES.arrayNode()
                .add("x").add(literal))}) {
            // node and length limits high, so only the depth check stands between the walk and the stack's end
            assertThat(new RuleEngine(new RuleLimits(10_000_000, 10_000_000, 4, 500, 10)).validate(rule, null).errors())
                    .extracting(RuleProblem::code).containsExactly("TOO_DEEP");
        }
    }

    @Test
    void aRuleThatDoesTooMuchWorkStops() {
        CompiledRule rule = engine.compile(JSON.readTree("""
                {"map": [{"var": "xs"}, {"+": [{"var": ""}, 1]}]}"""), null);
        String thousand = "[" + "1,".repeat(999) + "1]";

        assertThatThrownBy(() -> rule.evaluate(JSON.readTree("{\"xs\": " + thousand + "}")))
                .isInstanceOfSatisfying(RuleEvaluationException.class,
                        e -> assertThat(e.code()).isEqualTo("STEP_LIMIT"));
        assertThat(rule.evaluate(JSON.readTree("{\"xs\": [1, 2]}"))).isEqualTo(java.util.List.of(2.0, 3.0));
    }

    /** Three operator calls, but a 2 000-character string built: building counts, not only calling. */
    @Test
    void buildingBigValuesCountsTowardTheBudget() {
        CompiledRule rule = engine.compile(JSON.readTree("""
                {"cat": [{"var": "s"}, {"var": "s"}]}"""), null);

        assertThatThrownBy(() -> rule.evaluate(JSON.readTree("{\"s\": \"" + "x".repeat(1000) + "\"}")))
                .isInstanceOf(RuleEvaluationException.class);
        assertThat(rule.evaluate(JSON.readTree("{\"s\": \"ab\"}"))).isEqualTo("abab");
    }

    /** A compiled rule is immutable: one instance serves every record. */
    @Test
    void oneCompiledRuleEvaluatesManyRecords() {
        CompiledRule adult = engine.compile(JSON.readTree("{\">=\": [{\"var\": \"age\"}, 18]}"), null);

        assertThat(adult.matches(JSON.readTree("{\"age\": 20}"))).isTrue();
        assertThat(adult.matches(JSON.readTree("{\"age\": 12}"))).isFalse();
        assertThat(adult.matches(JSON.readTree("{}"))).isFalse();
    }

    private static ObjectNode data(String key, String value) {
        ObjectNode data = NODES.objectNode();
        data.put(key, value);
        return data;
    }

    private void assertStepLimit(String rule, JsonNode data) {
        CompiledRule compiled = engine.compile(JSON.readTree(rule), null);
        assertThatThrownBy(() -> compiled.evaluate(data)).isInstanceOfSatisfying(RuleEvaluationException.class,
                e -> assertThat(e.code()).isEqualTo("STEP_LIMIT"));
    }

    /** A list turned into text ("a,b,c") for a comparison is as big as its elements: that is work too. */
    @Test
    void turningAListIntoTextCountsTowardTheBudget() {
        String vars = String.join(", ", java.util.Collections.nCopies(5, "{\"var\": \"s\"}"));
        assertStepLimit("{\"<\": [[" + vars + "], 0]}", data("s", "x".repeat(300)));
        assertStepLimit("{\"cat\": [[" + vars + "]]}", data("s", "x".repeat(300)));
    }

    /** The response repeats every value the result holds, so its size counts too. */
    @Test
    void theSizeOfTheResultCountsTowardTheBudget() {
        assertStepLimit("[{\"var\": \"s\"}, {\"var\": \"s\"}, {\"var\": \"s\"}]", data("s", "x".repeat(200)));
        // matching only needs the truthiness, not the result's JSON
        assertThat(engine.compile(JSON.readTree("[{\"var\": \"s\"}, {\"var\": \"s\"}, {\"var\": \"s\"}]"), null)
                .matches(data("s", "x".repeat(200)))).isTrue();
    }

    /** {@code in} on strings scans the haystack: its length is charged, and the scan is linear. */
    @Test
    void searchingAStringCountsItsLength() {
        assertStepLimit("{\"in\": [\"b\", {\"var\": \"h\"}]}", data("h", "a".repeat(1_000)));

        RuleEngine generous = new RuleEngine(new RuleLimits(1_000, 100, 8, 100_000_000, 10));
        ObjectNode data = data("h", "a".repeat(2_000_000));
        data.put("n", "a".repeat(1_000_000) + "b");
        CompiledRule rule = generous.compile(JSON.readTree("{\"in\": [{\"var\": \"n\"}, {\"var\": \"h\"}]}"), null);
        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(2), () -> rule.matches(data))).isFalse();
        assertThat(rule.matches(data("h", "xxab"))).isFalse();
        data.put("h", "aaab");
        data.put("n", "aab");
        assertThat(rule.matches(data)).isTrue();
    }

    /** Operator names are text of the rule too; an unknown one is reported once, not with each of its arguments. */
    @Test
    void operatorNamesCountAndAnUnknownOperatorIsReportedOnce() {
        assertThat(validate(JSON.readTree("{\"" + "x".repeat(60) + "\": [1]}")).errors())
                .extracting(RuleProblem::code).contains("TOO_LONG");

        String nested = "{\"aaa\": [{\"bbb\": [{\"ccc\": [1]}]}]}";
        assertThat(validate(JSON.readTree(nested)).errors()).extracting(RuleProblem::path, RuleProblem::code)
                .containsExactly(tuple("", "UNKNOWN_OPERATOR"));

        RuleEngine generous = new RuleEngine(new RuleLimits(1_000_000, 100, 8, 500, 10));
        RuleProblem problem = generous.validate(JSON.readTree("{\"" + "y".repeat(40_000) + "\": 1}"), null)
                .errors().getFirst();
        assertThat(problem.message()).hasSizeLessThan(200);
    }

    /** A field path of 100 000 dots, checked against a schema and read 50 000 times: linear, not quadratic. */
    @Test
    void longFieldPathsCostLinearTime() {
        String path = ".".repeat(99_000);
        RuleEngine big = new RuleEngine(new RuleLimits(100_000, 2_000, 32, 100_000, 10));
        RuleSchema schema = new RuleSchema(Map.of("a", FieldType.NUMBER), java.util.Set.of());
        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> big.validate(JSON.readTree("{\"var\": \"" + path + "\"}"), schema));

        CompiledRule rule = big.compile(JSON.readTree(
                "{\"map\": [{\"var\": \"xs\"}, {\"var\": \"" + path + "\"}]}"), null);
        ObjectNode data = NODES.objectNode();
        var xs = data.putArray("xs");
        for (int i = 0; i < 30_000; i++) {
            xs.add(1);
        }
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertThatCode(() -> rule.matches(data))
                .doesNotThrowAnyException());
    }

    /** Inside a constant object the problem points at the exact value, not at the object. */
    @Test
    void problemsInsideAConstantObjectPointAtTheValue() {
        assertThat(validate(JSON.readTree("{\"==\": [{\"a\": {\"b\": {\"c/d\": {\"e\": 1}}}, \"z\": 0}, 1]}")).errors())
                .extracting(RuleProblem::path, RuleProblem::code).containsExactly(tuple("/==/0/a/b/c~1d", "TOO_DEEP"));
        assertThat(validate(JSON.readTree("{\"==\": [{\"z\": 0, \"k\": [1, \"" + "x".repeat(60) + "\"]}, 1]}")).errors())
                .extracting(RuleProblem::path, RuleProblem::code).containsExactly(tuple("/==/0/k/1", "TOO_LONG"));
    }
}
