package com.gucardev.jsonrulesengine.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ValuesTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static Object value(String json) {
        return Values.fromJson(JSON.readTree(json));
    }

    @Test
    void truthinessFollowsJsonLogic() {
        for (String falsy : List.of("0", "\"\"", "[]", "null", "false")) {
            assertThat(Values.truthy(value(falsy))).as(falsy).isFalse();
        }
        for (String truthy : List.of("1", "-1", "\"0\"", "\"false\"", "[0]", "{}", "true")) {
            assertThat(Values.truthy(value(truthy))).as(truthy).isTrue();
        }
        assertThat(Values.truthy(Double.NaN)).isFalse();
    }

    @Test
    void looseEqualityCoercesLikeJavaScript() {
        assertThat(Values.looseEquals(1.0, "1")).isTrue();
        assertThat(Values.looseEquals(0.0, false)).isTrue();
        assertThat(Values.looseEquals("", 0.0)).isTrue();
        assertThat(Values.looseEquals(null, null)).isTrue();
        assertThat(Values.looseEquals(null, 0.0)).isFalse();
        assertThat(Values.looseEquals("a", "A")).isFalse();
        assertThat(Values.looseEquals(Double.NaN, Double.NaN)).isFalse();
    }

    @Test
    void strictEqualityDoesNotCoerce() {
        assertThat(Values.strictEquals(1.0, "1")).isFalse();
        assertThat(Values.strictEquals(1.0, 1.0)).isTrue();
        assertThat(Values.strictEquals("a", "a")).isTrue();
        assertThat(Values.strictEquals(null, null)).isTrue();
    }

    @Test
    void comparisonIsLexicographicForTwoStringsAndNumericOtherwise() {
        assertThat(Values.compare("10", "9")).isNegative();
        assertThat(Values.compare(10.0, "9")).isPositive();
        assertThat(Values.compare("abc", 1.0)).isNull();
        assertThat(Values.compare(null, 0.0)).isZero();
    }

    @Test
    void numbersAndText() {
        assertThat(Values.toNumber(" 12.5 ")).isEqualTo(12.5);
        assertThat(Values.toNumber("")).isZero();
        assertThat(Values.toNumber(true)).isEqualTo(1.0);
        assertThat(Values.toNumber("12abc")).isNaN();
        assertThat(Values.text(1.0)).isEqualTo("1");
        assertThat(Values.text(1.5)).isEqualTo("1.5");
        assertThat(Values.text(null)).isEqualTo("null");
        assertThat(Values.text(List.of(1.0, "a"))).isEqualTo("1,a");
    }

    @Test
    void jsonRoundTripAndNonFiniteNumbersBecomeNull() {
        assertThat(value("{\"a\": [1, \"x\", null, true]}")).isEqualTo(Map.of("a", java.util.Arrays.asList(1.0, "x", null, true)));
        assertThat(Values.toJson(Double.POSITIVE_INFINITY).isNull()).isTrue();
        assertThat(Values.toJson(Double.NaN).isNull()).isTrue();
        assertThat(Values.toJson(3.0).toString()).isEqualTo("3");
    }
}
