package com.gucardev.jsonrulesengine.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = {"rules.max-batch-size=3", "rules.max-evaluation-steps=200", "rules.max-body-size=64KB"})
@AutoConfigureMockMvc
class RulesApiTest {

    private static final String ADULT = "{\">=\": [{\"var\": \"age\"}, 18]}";

    @Autowired
    MockMvc mvc;

    private ResultActions post(String path, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void aValidationListsErrorsAndWarnings() throws Exception {
        post("/api/rule-validations", """
                {"rule": {"and": [{"==": [{"var": "age"}, "18"]}, {"var": "nme"}]},
                 "schema": {"fields": {"age": "NUMBER", "name": "STRING"}}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errors[0].path").value("/and/1"))
                .andExpect(jsonPath("$.errors[0].code").value("UNKNOWN_FIELD"))
                .andExpect(jsonPath("$.warnings[0].code").value("TYPE_MISMATCH"));
    }

    @Test
    void anEvaluationReturnsTheResult() throws Exception {
        post("/api/rule-evaluations", "{\"rule\": " + ADULT + ", \"data\": {\"age\": 20}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value(true))
                .andExpect(jsonPath("$.matches").value(true));
        post("/api/rule-evaluations", """
                {"rule": {"/": [{"var": "a"}, {"var": "b"}]}, "data": {"a": 1, "b": 0}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").isEmpty())
                .andExpect(jsonPath("$.matches").value(false));
    }

    @Test
    void anInvalidRuleIs422WithThePathOfEachError() throws Exception {
        post("/api/rule-evaluations", """
                {"rule": {"and": [{"==": [1]}, {"rnd": []}]}, "data": {}}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("RULE_INVALID"))
                .andExpect(jsonPath("$.errors[0].path").value("/and/0/=="))
                .andExpect(jsonPath("$.errors[0].code").value("ARITY"))
                .andExpect(jsonPath("$.errors[1].code").value("UNKNOWN_OPERATOR"));
    }

    @Test
    void tooMuchWorkIs422() throws Exception {
        post("/api/rule-evaluations", """
                {"rule": {"map": [{"var": "xs"}, {"var": ""}]}, "data": {"xs": [%s]}}"""
                .formatted("1,".repeat(299) + "1"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EVALUATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].code").value("STEP_LIMIT"));
    }

    /** Each record on its own: one over the step budget fails, the others still get their result. */
    @Test
    void aBatchEvaluatesEachRecordIndependently() throws Exception {
        post("/api/rule-evaluations/batch", """
                {"rule": {"some": [{"var": "xs"}, {">": [{"var": ""}, 1]}]},
                 "records": [{"xs": [1, 2]}, {"xs": [%s]}, {"xs": []}]}""".formatted("0,".repeat(299) + "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.matched").value(1))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.results[0].matches").value(true))
                .andExpect(jsonPath("$.results[1].error.code").value("STEP_LIMIT"))
                .andExpect(jsonPath("$.results[1].matches").doesNotExist())
                .andExpect(jsonPath("$.results[2].index").value(2))
                .andExpect(jsonPath("$.results[2].matches").value(false))
                .andExpect(jsonPath("$.results[2].error").doesNotExist());
    }

    @Test
    void aBatchOverTheLimitIs422() throws Exception {
        post("/api/rule-evaluations/batch", "{\"rule\": " + ADULT + ", \"records\": [{}, {}, {}, {}]}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BATCH_TOO_LARGE"));
    }

    @Test
    void badRequestsAre400() throws Exception {
        post("/api/rule-evaluations", "{\"data\": {}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("rule"));
        post("/api/rule-evaluations", "{\"rule\": ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        post("/api/rule-validations", "{\"rule\": 1, \"schema\": {\"fields\": {\"age\": \"INTEGER\"}}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    /** Deeper than Jackson's nesting limit: refused while parsing, before the rule engine sees it. */
    @Test
    void aRuleNestedThousandsOfLevelsDeepIs400() throws Exception {
        post("/api/rule-validations", "{\"rule\": " + "[".repeat(5000) + "]".repeat(5000) + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void aRuleNestedDeeperThanTheLimitIs422() throws Exception {
        post("/api/rule-evaluations", "{\"rule\": " + "{\"!\": ".repeat(40) + "true" + "}".repeat(40) + "}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].code").value("TOO_DEEP"));
    }

    @Test
    void aSchemaWithNullsIs400() throws Exception {
        post("/api/rule-validations", "{\"rule\": 1, \"schema\": {\"fields\": {\"a\": null}}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        post("/api/rule-validations", "{\"rule\": 1, \"schema\": {\"allowedOperators\": [null]}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    /** {@code null} is not a rule: the same 400 as a missing one, not an evaluation of null. */
    @Test
    void aNullRuleIs400() throws Exception {
        post("/api/rule-evaluations", "{\"rule\": null, \"data\": {}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("rule"));
    }

    /** The body is capped before it is parsed: a batch's record limit alone does not bound memory. */
    @Test
    void aBodyOverTheLimitIs413() throws Exception {
        post("/api/rule-evaluations/batch", "{\"rule\": " + ADULT + ", \"records\": [{\"s\": \""
                + "x".repeat(100 * 1024) + "\"}]}")
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value("CONTENT_TOO_LARGE"));
    }
}
