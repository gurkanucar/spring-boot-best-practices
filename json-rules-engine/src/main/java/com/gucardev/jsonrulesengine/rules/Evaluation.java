package com.gucardev.jsonrulesengine.rules;

/** The work budget of one evaluation. */
final class Evaluation {

    private final long maxSteps;
    private long steps;

    Evaluation(long maxSteps) {
        this.maxSteps = maxSteps;
    }

    /** One operator call or one iteration step. */
    void step() {
        charge(1);
    }

    /** Turning {@code value} into text: as much work as the text is long. */
    void chargeText(Object value) {
        charge(Values.textLength(value, maxSteps - steps + 1));
    }

    /** The result goes into a response: as much work as its JSON is big. */
    void chargeResult(Object value) {
        charge(Values.size(value, maxSteps - steps + 1));
    }

    /** {@code units} of work: the size of a list or string the rule builds. */
    void charge(long units) {
        steps += units;
        if (steps > maxSteps) {
            throw new RuleEvaluationException("STEP_LIMIT",
                    "The rule did more than " + maxSteps + " steps of work on this record");
        }
    }
}
