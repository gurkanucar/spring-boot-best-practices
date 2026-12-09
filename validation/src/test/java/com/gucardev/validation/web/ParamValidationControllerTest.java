package com.gucardev.validation.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gucardev.validation.config.LocaleConfig;
import com.gucardev.validation.error.ProblemDetailFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ParamValidationController.class)
@Import({LocaleConfig.class, ProblemDetailFactory.class})
class ParamValidationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void acceptsValidPathVariable() throws Exception {
        mockMvc.perform(get("/api/params/users/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7));
    }

    @Test
    void rejectsPathVariableBelowMinimum() throws Exception {
        mockMvc.perform(get("/api/params/users/0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Dogrulama Hatasi"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].code").value("Min"));
    }

    @Test
    void acceptsValidRequestParam() throws Exception {
        mockMvc.perform(get("/api/params/users/search").param("email", "ayse@example.com"))
                .andExpect(status().isOk());
    }

    @Test
    void rejectsInvalidRequestParam() throws Exception {
        mockMvc.perform(get("/api/params/users/search").param("email", "gecersiz"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("email"))
                .andExpect(jsonPath("$.errors[0].code").value("Email"))
                .andExpect(jsonPath("$.errors[0].message").value("Gecerli bir e-posta adresi giriniz"));
    }

    // Paging parameters get an upper bound too: an unbounded size is a cheap way to make the
    // server load everything, and an unbounded page overflows (page - 1) * size.
    @Test
    void pageAndSizeDefaults() throws Exception {
        mockMvc.perform(get("/api/params/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.offset").value(0));
    }

    @Test
    void pageMustBeAtLeastOne() throws Exception {
        mockMvc.perform(get("/api/params/users").param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value("Min"));
    }

    @Test
    void sizeIsCapped() throws Exception {
        mockMvc.perform(get("/api/params/users").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"))
                .andExpect(jsonPath("$.errors[0].code").value("Max"));
    }

    @Test
    void hugePageIsRejectedBeforeAnyArithmetic() throws Exception {
        mockMvc.perform(get("/api/params/users").param("page", "2147483647").param("size", "100"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value("Max"));
    }
}
