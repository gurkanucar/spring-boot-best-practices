package com.gucardev.restapidesign.course;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** PATCH with application/merge-patch+json (RFC 7396): absent = keep, null = clear, value = set. */
@SpringBootTest
@AutoConfigureMockMvc
class CourseMergePatchTest {

    private static final String MERGE_PATCH = "application/merge-patch+json";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CourseStore courses;

    private long id;

    @BeforeEach
    void course() {
        courses.clear();
        id = courses.create("Intro", "An introduction", 10).id();
    }

    private ResultActions mergePatch(String body) throws Exception {
        return mockMvc.perform(patch("/api/v1/courses/" + id).header("If-Match", "\"0\"")
                .contentType(MERGE_PATCH).content(body));
    }

    @Test
    void absentKeepsNullClearsValueSets() throws Exception {
        mergePatch("{\"description\": null, \"capacity\": 30}")
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.title").value("Intro"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.capacity").value(30));
    }

    @Test
    void jsonPatchStillTreatsNullAsKeep() throws Exception {
        mockMvc.perform(patch("/api/v1/courses/" + id).header("If-Match", "\"0\"")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\": null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("An introduction"));
    }

    @Test
    void nullOnARequiredFieldIs400() throws Exception {
        mergePatch("{\"title\": null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("title"))
                .andExpect(jsonPath("$.errors[0].code").value("NotBlank"));
        mergePatch("{\"capacity\": null}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("capacity"))
                .andExpect(jsonPath("$.errors[0].code").value("NotNull"));
    }

    @Test
    void valuesAreValidatedLikePut() throws Exception {
        mergePatch("{\"title\": \" \", \"capacity\": 0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void nonObjectBodyIs400() throws Exception {
        for (String body : new String[] {"[]", "\"x\"", "null"}) {
            mergePatch(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        }
    }

    @Test
    void wrongTypeIs400() throws Exception {
        mergePatch("{\"capacity\": \"ten\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("capacity"))
                .andExpect(jsonPath("$.errors[0].code").value("Type"));
        mergePatch("{\"title\": 5}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("title"));
    }

    @Test
    void unknownMemberIs400() throws Exception {
        mergePatch("{\"titel\": \"typo\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("titel"))
                .andExpect(jsonPath("$.errors[0].code").value("Unknown"));
    }

    @Test
    void statusIsReadOnly() throws Exception {
        mergePatch("{\"status\": \"PUBLISHED\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("status"))
                .andExpect(jsonPath("$.errors[0].code").value("ReadOnly"));
    }

    @Test
    void requiresIfMatch() throws Exception {
        mockMvc.perform(patch("/api/v1/courses/" + id).contentType(MERGE_PATCH).content("{}"))
                .andExpect(status().isPreconditionRequired());
    }

    @Test
    void staleIfMatchIs412() throws Exception {
        mockMvc.perform(patch("/api/v1/courses/" + id).header("If-Match", "\"7\"")
                        .contentType(MERGE_PATCH).content("{}"))
                .andExpect(status().isPreconditionFailed());
    }
}
