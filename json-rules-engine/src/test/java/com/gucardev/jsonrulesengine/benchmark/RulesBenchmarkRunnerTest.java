package com.gucardev.jsonrulesengine.benchmark;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.OptionsBuilder;

/**
 * Runs {@link RulesBenchmark} (about a minute). Named *Test so surefire picks it up at all. Two switches keep it out of every normal run:
 * <ul>
 *   <li>{@code @Tag("benchmark")}: Maven's surefire excludes the tag ({@code excluded.test.groups} in the pom);</li>
 *   <li>{@code @EnabledIfSystemProperty}: IDE runners do not read surefire's configuration and would run every
 *       test in the package; without {@code -Dbenchmark=true} this one is skipped there too.</li>
 * </ul>
 * <pre>./mvnw test -Dgroups=benchmark -Dexcluded.test.groups= -Dbenchmark=true</pre>
 * Results are printed and written to {@code target/jmh-rules.json}.
 */
@Tag("benchmark")
@EnabledIfSystemProperty(named = "benchmark", matches = "true")
class RulesBenchmarkRunnerTest {

    @Test
    void runRulesBenchmark() throws Exception {
        new Runner(new OptionsBuilder()
                .include(RulesBenchmark.class.getName())
                .resultFormat(ResultFormatType.JSON)
                .result("target/jmh-rules.json")
                .build())
                .run();
    }
}
