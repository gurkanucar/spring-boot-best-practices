package com.gucardev.jsonrulesengine.benchmark;

import static org.assertj.core.api.Assertions.assertThat;

import com.gucardev.jsonrulesengine.rules.RuleEngine;
import com.gucardev.jsonrulesengine.rules.RuleLimits;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.JsonNode;

/** A normal test: the benchmark would happily measure a rule that is broken. */
class BenchmarkScenariosTest {

    private final RuleEngine engine = new RuleEngine(RuleLimits.defaults());

    @ParameterizedTest
    @EnumSource(BenchmarkScenarios.class)
    void everyScenarioCompilesAndDecidesTheSampleRecordsCorrectly(BenchmarkScenarios scenario) {
        var rule = engine.compile(scenario.rule(), null);

        assertThat(rule.warnings()).isEmpty();
        assertThat(rule.matches(scenario.matching())).isTrue();
        assertThat(rule.matches(scenario.notMatching())).isFalse();
    }

    @ParameterizedTest
    @EnumSource(BenchmarkScenarios.class)
    void generatedRecordsAreAMixOfBoth(BenchmarkScenarios scenario) {
        var rule = engine.compile(scenario.rule(), null);
        JsonNode[] records = scenario.records(1_000);

        long matching = java.util.Arrays.stream(records).filter(rule::matches).count();
        assertThat(matching).isBetween(50L, 950L);
    }
}
