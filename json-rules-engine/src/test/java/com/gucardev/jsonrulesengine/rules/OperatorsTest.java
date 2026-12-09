package com.gucardev.jsonrulesengine.rules;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

/** Every operator, with JsonLogic's own examples where it has one. Columns: rule | data | expected result. */
class OperatorsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final RuleEngine engine = new RuleEngine(RuleLimits.defaults());

    private void check(String rule, String data, String expected) {
        Object result = engine.compile(JSON.readTree(rule), null).evaluate(JSON.readTree(data));
        assertThat(Values.toJson(result).toString()).as(rule).isEqualTo(JSON.readTree(expected).toString());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"var": "a"}                                   | {"a": 1}                      | 1
            {"var": ["a"]}                                 | {"a": 1}                      | 1
            {"var": "customer.age"}                        | {"customer": {"age": 40}}     | 40
            {"var": "items.1"}                             | {"items": ["x", "y"]}         | "y"
            {"var": 1}                                     | ["x", "y"]                    | "y"
            {"var": ["missing", 26]}                       | {}                            | 26
            {"var": ""}                                    | 5                             | 5
            {"var": "a.b.c"}                               | {"a": 1}                      | null
            {"var": ["a", 5]}                              | {"a": null}                   | null
            {"var": ["a.b", 5]}                            | {"a": null}                   | 5
            {"var": ["xs.0", 7]}                           | {"xs": [null]}                | null
            {"var": ["xs.5", 7]}                           | {"xs": [1]}                   | 7
            """)
    void var(String rule, String data, String expected) {
        check(rule, data, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"==": [1, 1]}                     | {} | true
            {"==": [1, "1"]}                   | {} | true
            {"==": [0, false]}                 | {} | true
            {"!=": [1, 2]}                     | {} | true
            {"===": [1, "1"]}                  | {} | false
            {"!==": [1, "1"]}                  | {} | true
            {"<": [1, 2]}                      | {} | true
            {"<": [1, 2, 3]}                   | {} | true
            {"<": [1, 1, 3]}                   | {} | false
            {"<=": [1, 1, 3]}                  | {} | true
            {">": ["10", 9]}                   | {} | true
            {">": ["10", "9"]}                 | {} | false
            {">=": [{"var": "age"}, 18]}       | {"age": "18"} | true
            {"<": [{"var": "age"}, 18]}        | {} | true
            {"<": ["abc", 18]}                 | {} | false
            """)
    void comparison(String rule, String data, String expected) {
        check(rule, data, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"!": [true]}                                       | {} | false
            {"!": true}                                         | {} | false
            {"!!": [[]]}                                        | {} | false
            {"!!": ["0"]}                                       | {} | true
            {"and": [true, "a", 3]}                             | {} | 3
            {"and": [true, "", 3]}                              | {} | ""
            {"or": [false, 0, "a"]}                             | {} | "a"
            {"or": [false, 0]}                                  | {} | 0
            {"if": [true, "yes", "no"]}                         | {} | "yes"
            {"if": [false, "yes", "no"]}                        | {} | "no"
            {"if": [false, "a", false, "b", "c"]}               | {} | "c"
            {"if": [false, "a"]}                                | {} | null
            {"in": ["Spring", "Springfield"]}                   | {} | true
            {"in": ["b", ["a", "b"]]}                           | {} | true
            {"in": [1, ["1"]]}                                  | {} | false
            {"in": ["x", 5]}                                    | {} | false
            {"in": ["", ""]}                                    | {} | false
            {"in": ["", "a"]}                                   | {} | true
            """)
    void logic(String rule, String data, String expected) {
        check(rule, data, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"+": [1, 2, 3]}                   | {} | 6
            {"+": ["1", "2"]}                  | {} | 3
            {"+": "3.5"}                       | {} | 3.5
            {"-": [5, 2]}                      | {} | 3
            {"-": 2}                           | {} | -2
            {"*": [2, 3, 4]}                   | {} | 24
            {"/": [7, 2]}                      | {} | 3.5
            {"/": [1, 0]}                      | {} | null
            {"%": [7, 3]}                      | {} | 1
            {"%": [7, 0]}                      | {} | null
            {"+": [1, "abc"]}                  | {} | null
            {"min": [3, 1, 2]}                 | {} | 1
            {"max": [3, 1, 2]}                 | {} | 3
            {"max": []}                        | {} | null
            {"cat": ["I love ", "pie", 1.5]}   | {} | "I love pie1.5"
            {"cat": [1, null, [1, 2]]}         | {} | "11,2"
            {"cat": ["a", null]}               | {} | "a"
            {"cat": [1e21]}                    | {} | "1e+21"
            {"cat": [-1.23e22]}                | {} | "-1.23e+22"
            {"cat": [1e20]}                    | {} | "100000000000000000000"
            {"cat": [1e-7]}                    | {} | "1e-7"
            {"cat": [1.5e-7]}                  | {} | "1.5e-7"
            {"cat": [0.000001]}                | {} | "0.000001"
            {"+": [null, 1]}                   | {} | null
            {"+": ["12px", 1]}                 | {} | 13
            {"+": ["", 1]}                     | {} | null
            {"+": [" 2.5e1x", 1]}              | {} | 26
            {"*": ["2px", 3]}                  | {} | 6
            {"*": [true, 3]}                   | {} | null
            {"-": ["5", true]}                 | {} | 4
            """)
    void arithmeticAndText(String rule, String data, String expected) {
        check(rule, data, expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"map": [{"var": "xs"}, {"*": [{"var": ""}, 2]}]}             | {"xs": [1, 2, 3]}  | [2, 4, 6]
            {"filter": [{"var": "xs"}, {">": [{"var": ""}, 1]}]}          | {"xs": [1, 2, 3]}  | [2, 3]
            {"some": [{"var": "xs"}, {">": [{"var": ""}, 2]}]}            | {"xs": [1, 2, 3]}  | true
            {"all": [{"var": "xs"}, {">": [{"var": ""}, 0]}]}             | {"xs": [1, 2, 3]}  | true
            {"all": [[], {">": [{"var": ""}, 0]}]}                        | {}                 | false
            {"none": [{"var": "xs"}, {">": [{"var": ""}, 5]}]}            | {"xs": [1, 2, 3]}  | true
            {"some": [{"var": "orders"}, {">=": [{"var": "total"}, 100]}]} | {"orders": [{"total": 50}, {"total": 120}]} | true
            {"map": [{"var": "nothing"}, 1]}                              | {}                 | []
            [1, {"var": "a"}]                                             | {"a": 2}           | [1, 2]
            """)
    void arrays(String rule, String data, String expected) {
        check(rule, data, expected);
    }
}
