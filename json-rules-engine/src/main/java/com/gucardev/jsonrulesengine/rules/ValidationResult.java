package com.gucardev.jsonrulesengine.rules;

import java.util.List;

public record ValidationResult(boolean valid, List<RuleProblem> errors, List<RuleProblem> warnings) {
}
