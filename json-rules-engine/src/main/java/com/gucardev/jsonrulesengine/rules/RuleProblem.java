package com.gucardev.jsonrulesengine.rules;

/**
 * Something wrong with a rule.
 *
 * @param path JSON Pointer to the place in the rule: {@code /and/1/>=/0} is the first argument of the {@code >=}
 *             that is the second argument of {@code and}; {@code ""} is the whole rule
 */
public record RuleProblem(Severity severity, String path, String code, String message) {
}
