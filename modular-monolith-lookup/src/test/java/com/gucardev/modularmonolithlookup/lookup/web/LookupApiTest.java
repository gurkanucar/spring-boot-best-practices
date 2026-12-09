package com.gucardev.modularmonolithlookup.lookup.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "lookup.seed-demo-data=false")
@AutoConfigureMockMvc
class LookupApiTest {

    @Autowired
    MockMvc mvc;

    String code;

    @BeforeEach
    void lookup() throws Exception {
        code = "c-" + UUID.randomUUID().toString().substring(0, 8);
        send(post("/api/lookups"), """
                {"code": "%s", "name": "Cities",
                 "attributes": [{"name": "plate", "label": "Plate", "type": "NUMBER", "required": true}]}"""
                .formatted(code))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.attributes[0].type").value("NUMBER"));
    }

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                               String body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void item(String value, String label, int plate) throws Exception {
        send(post("/api/lookups/{code}/items", code), """
                {"value": "%s", "label": "%s", "attributes": {"plate": %d}}""".formatted(value, label, plate))
                .andExpect(status().isCreated());
    }

    @Test
    void aBadCodeIsAFieldError() throws Exception {
        send(post("/api/lookups"), "{\"code\": \"Bad Code\", \"name\": \"X\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("code"))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_FORMAT"));
    }

    @Test
    void anUnknownLookupIs404() throws Exception {
        mvc.perform(get("/api/lookups/no-such-lookup"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOOKUP_NOT_FOUND"))
                .andExpect(jsonPath("$.errors").isArray());
    }

    @Test
    void itemsArePagedFromOne() throws Exception {
        for (int i = 1; i <= 3; i++) {
            item("v" + i, "Item " + i, i);
        }
        mvc.perform(get("/api/lookups/{code}/items", code).param("page", "2").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].value").value("v3"))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/lookups/{code}/items", code).param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("size"));
        mvc.perform(get("/api/lookups/{code}/items", code).param("page", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchTreatsPercentLiterally() throws Exception {
        item("half", "50% off", 1);
        item("full", "Full price", 2);
        mvc.perform(get("/api/lookups/{code}/items", code).param("q", "%"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.content[0].value").value("half"));
    }

    @Test
    void itemLifecycle() throws Exception {
        item("izmir", "Izmir", 35);
        send(put("/api/lookups/{code}/items/{value}", code, "izmir"),
                "{\"label\": \"Izmir (Smyrna)\", \"sortOrder\": 1, \"attributes\": {\"plate\": 35}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Izmir (Smyrna)"));
        mvc.perform(post("/api/lookups/{code}/items/{value}/deactivate", code, "izmir"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/lookups/{code}/items", code).param("active", "true"))
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(post("/api/lookups/{code}/items/{value}/activate", code, "izmir"))
                .andExpect(jsonPath("$.active").value(true));
        mvc.perform(get("/api/lookups/{code}/items/{value}", code, "nowhere"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    }

    @Test
    void schemaChangeThatDoesNotFitIs422() throws Exception {
        item("izmir", "Izmir", 35);
        send(put("/api/lookups/{code}", code), """
                {"name": "Cities", "attributes": [
                  {"name": "plate", "label": "Plate", "type": "NUMBER", "required": true},
                  {"name": "region", "label": "Region", "type": "TEXT", "required": true}]}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SCHEMA_DOES_NOT_FIT"))
                .andExpect(jsonPath("$.errors[0].field").value("attributes.region"));
    }

    @Test
    void deleteIs204WhenEmptyAnd409WithItems() throws Exception {
        item("izmir", "Izmir", 35);
        mvc.perform(delete("/api/lookups/{code}", code))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOOKUP_NOT_EMPTY"));

        send(post("/api/lookups"), "{\"code\": \"%s-e\", \"name\": \"Empty\"}".formatted(code))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/lookups/{code}", code + "-e")).andExpect(status().isNoContent());
    }

    @Test
    void lookupsAreListedAndSearched() throws Exception {
        mvc.perform(get("/api/lookups").param("q", code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].code").value(code))
                .andExpect(jsonPath("$.content[0].itemCount").value(0));
    }
}
