package com.gucardev.modularmonolithlookup.lookup.internal;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The attribute schema and item attributes are stored as JSON text. */
final class LookupJson {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private LookupJson() {
    }

    static String write(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    static List<AttributeDefinition> schema(String json) {
        return MAPPER.readValue(json, new TypeReference<List<AttributeDefinition>>() { });
    }

    static Map<String, Object> attributes(String json) {
        return MAPPER.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() { });
    }

    static JsonNode tree(Object value) {
        return MAPPER.valueToTree(value);
    }
}
