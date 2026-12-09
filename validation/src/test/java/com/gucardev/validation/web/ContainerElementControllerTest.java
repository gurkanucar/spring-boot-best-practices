package com.gucardev.validation.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.validation.config.JacksonConfig;
import com.gucardev.validation.config.LocaleConfig;
import com.gucardev.validation.error.ProblemDetailFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(ContainerElementController.class)
@Import({LocaleConfig.class, ProblemDetailFactory.class, JacksonConfig.class})
class ContainerElementControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private ResultActions send(String body) throws Exception {
        return mockMvc.perform(post("/api/containers/users/preferences")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void validPreferencesAreAccepted() throws Exception {
        send("""
                {"tags": ["vip"], "channels": {"work": "EMAIL"}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags[0]").value("vip"));
    }

    @Test
    void listElementErrorsCarryTheIndex() throws Exception {
        send("{\"tags\": [\"ok\", \"\", \"" + "t".repeat(31) + "\"], \"channels\": {}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[?(@.field == 'tags[1]')].code").value("NotBlank"))
                .andExpect(jsonPath("$.errors[?(@.field == 'tags[2]')].code").value("Size"));
    }

    @Test
    void mapKeyErrorsAreReported() throws Exception {
        send("""
                {"tags": [], "channels": {"": "EMAIL"}}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("channels[]"))
                .andExpect(jsonPath("$.errors[0].rejectedValue").value(""))
                .andExpect(jsonPath("$.errors[0].code").value("NotBlank"));
    }

    @Test
    void unknownEnumValueIsMalformed() throws Exception {
        send("""
                {"tags": [], "channels": {"work": "FAX"}}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(0));
    }

    @Test
    void tooManyTagsIsASizeError() throws Exception {
        send("{\"tags\": [" + "\"t\",".repeat(10) + "\"t\"], \"channels\": {}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'tags')].code").value("Size"));
    }

    // Jackson refuses a null map value before validation runs (JacksonConfig); the key is in the path.
    @Test
    void nullMapValueIsAFieldErrorWithTheKey() throws Exception {
        send("""
                {"tags": [], "channels": {"work": null}}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("channels[work]"))
                .andExpect(jsonPath("$.errors[0].code").value("NotNull"))
                .andExpect(jsonPath("$.errors[0].message").value("Liste ve map elemanlari bos olamaz"));
    }
}
