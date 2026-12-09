package com.gucardev.jsonrulesengine.benchmark;

import com.gucardev.jsonrulesengine.rules.CompiledRule;
import com.gucardev.jsonrulesengine.rules.RuleEngine;
import com.gucardev.jsonrulesengine.rules.RuleLimits;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;
import tools.jackson.databind.JsonNode;

/**
 * Compile once and evaluate many times, against compiling for every record. Run through
 * {@link RulesBenchmarkRunnerTest}; JMH generates the harness from these annotations while the tests compile.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 2, time = 1)
@Measurement(iterations = 3, time = 1)
@Fork(1)
public class RulesBenchmark {

    private static final int RECORDS = 1_024;

    @Param({"ELIGIBILITY", "DISCOUNT_TIERS", "ORDER_HISTORY"})
    public BenchmarkScenarios scenario;

    private RuleEngine engine;
    private JsonNode rule;
    private CompiledRule compiled;
    private JsonNode[] records;
    private int cursor;

    @Setup
    public void setUp() {
        engine = new RuleEngine(RuleLimits.defaults());
        rule = scenario.rule();
        compiled = engine.compile(rule, null);
        records = scenario.records(RECORDS);
    }

    private JsonNode next() {
        cursor = (cursor + 1) & (RECORDS - 1);
        return records[cursor];
    }

    /** Parsing is not included: the rule is already a JsonNode, as it is when it arrives in a request. */
    @Benchmark
    public CompiledRule compileOnly() {
        return engine.compile(rule, null);
    }

    /** The intended use: one compiled rule, evaluated for each record. */
    @Benchmark
    public boolean evaluateCompiled() {
        return compiled.matches(next());
    }

    /** What happens when a rule is compiled again for every record. */
    @Benchmark
    public boolean compileAndEvaluate() {
        return engine.compile(rule, null).matches(next());
    }
}
