package com.gucardev.modularmonolithlookup.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest(properties = "lookup.seed-demo-data=false")
@AutoConfigureMockMvc
@Import(ErrorMappingTest.Failing.class)
class ErrorMappingTest {

    /** Stands in for two writers of the same row: the loser's version check fails at flush. */
    @TestConfiguration
    @RestController
    static class Failing {

        @GetMapping("/test/stale")
        String stale() {
            throw new ObjectOptimisticLockingFailureException("LookupItem", "42");
        }
    }

    @Autowired
    MockMvc mvc;

    @Test
    void aLostVersionRaceIs409NotA500() throws Exception {
        mvc.perform(get("/test/stale"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"));
    }

    @Test
    void aHugePageIs400NotA500() throws Exception {
        for (String path : new String[] {"/api/lookups", "/api/orders"}) {
            mvc.perform(get(path).param("page", "300000000"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].field").value("page"));
        }
    }

    @Test
    void theCodeForASpringMvcErrorHasTheResponseStatus() {
        for (int status : new int[] {400, 404, 405, 406, 413, 415, 503}) {
            assertThat(CommonErrorCode.forStatus(status).status().value()).as("forStatus(%d)", status).isEqualTo(status);
        }
    }
}
