package com.gucardev.jsonrulesengine.rules;

import java.util.Map;
import java.util.Set;

/**
 * What a rule may refer to.
 *
 * @param fields           known fields by dot path ({@code customer.age}) and their types
 * @param allowedOperators operators a rule may use ({@code var} included); empty means all of them
 */
public record RuleSchema(Map<String, FieldType> fields, Set<String> allowedOperators) {

    public RuleSchema {
        fields = fields == null ? Map.of() : Map.copyOf(fields);
        allowedOperators = allowedOperators == null ? Set.of() : Set.copyOf(allowedOperators);
    }
}
