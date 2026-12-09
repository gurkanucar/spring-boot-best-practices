package com.gucardev.restapidesign.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Every problem has a code - including the ones Spring MVC produces before a controller runs. */
@SpringBootTest
@AutoConfigureMockMvc
class ErrorResponsesTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void validationFailureIsValidationFailed() throws Exception {
        mockMvc.perform(post("/api/v1/courses").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"\", \"capacity\": 0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void missingCourseIsCourseNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/courses/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COURSE_NOT_FOUND"));
    }

    @Test
    void unknownPathIs404ResourceNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/nothing-here"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void wrongMethodIs405() throws Exception {
        mockMvc.perform(delete("/api/v1/courses"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void wrongContentTypeIs415() throws Exception {
        mockMvc.perform(post("/api/v1/courses").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void malformedJsonIs400Malformed() throws Exception {
        mockMvc.perform(post("/api/v1/courses").contentType(MediaType.APPLICATION_JSON).content("{\"title\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void unsupportedSortIs400InvalidParameter() throws Exception {
        mockMvc.perform(get("/api/v1/courses").param("sortBy", "nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    // X-Request-Id: the client may send one; every response has one; every problem repeats it as traceId.
    @Test
    void responseEchoesASafeRequestId() throws Exception {
        mockMvc.perform(get("/api/v1/courses/999999").header("X-Request-Id", "abc-123"))
                .andExpect(header().string("X-Request-Id", "abc-123"))
                .andExpect(jsonPath("$.traceId").value("abc-123"));
    }

    @Test
    void generatesAnIdWhenMissing() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/courses/999999")).andReturn();
        String id = result.getResponse().getHeader("X-Request-Id");
        assertThat(id).matches("[0-9a-f-]{36}");
        assertThat(result.getResponse().getContentAsString()).contains("\"traceId\":\"" + id + "\"");
    }

    @Test
    void unsafeIdIsReplaced() throws Exception {
        for (String unsafe : new String[] {"a b", "x".repeat(65), "a\u0001b"}) {
            String id = mockMvc.perform(get("/api/v1/courses").header("X-Request-Id", unsafe))
                    .andReturn().getResponse().getHeader("X-Request-Id");
            assertThat(id).isNotEqualTo(unsafe).matches("[0-9a-f-]{36}");
        }
    }

    @Test
    void frameworkErrorsCarryTraceId() throws Exception {
        mockMvc.perform(delete("/api/v1/courses").header("X-Request-Id", "r-405"))
                .andExpect(jsonPath("$.traceId").value("r-405"));
    }

    @Test
    void successfulResponsesCarryTheHeaderToo() throws Exception {
        mockMvc.perform(get("/api/v1/courses").header("X-Request-Id", "ok-1"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "ok-1"));
    }

    // Students have no merge patch: a merge patch body must not be read as a DTO where null means "keep".
    @Test
    void mergePatchOnStudentsIs415() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch("/api/v1/students/1")
                        .header("If-Match", "\"0\"").contentType("application/merge-patch+json")
                        .content("{\"phoneNumber\": null}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }
}
