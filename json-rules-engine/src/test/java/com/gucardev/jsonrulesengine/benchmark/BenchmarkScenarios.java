package com.gucardev.jsonrulesengine.benchmark;

import java.util.Random;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Rules of the kind users write, with records to run them on. */
public enum BenchmarkScenarios {

    /** A few comparisons joined with and/or: a campaign's audience. */
    ELIGIBILITY("""
            {"and": [
              {">=": [{"var": "customer.age"}, 18]},
              {"in": [{"var": "customer.country"}, ["TR", "DE", "NL"]]},
              {"or": [{"==": [{"var": "customer.consent"}, true]}, {">": [{"var": "customer.spent"}, 1000]}]}
            ]}"""),

    /** An if chain computing a discount, compared with a threshold. */
    DISCOUNT_TIERS("""
            {">=": [
              {"if": [
                {">=": [{"var": "customer.spent"}, 5000]}, 15,
                {">=": [{"var": "customer.spent"}, 1000]}, 10,
                {"==": [{"var": "customer.consent"}, true]}, 5,
                0
              ]},
              10
            ]}"""),

    /** Iterating a list in the record: any recent order above a total. */
    ORDER_HISTORY("""
            {"some": [{"var": "orders"},
              {"and": [{">=": [{"var": "total"}, 250]}, {"==": [{"var": "status"}, "DELIVERED"]}]}]}""");

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String[] COUNTRIES = {"TR", "DE", "NL", "FR", "US"};
    private static final String[] STATUSES = {"DELIVERED", "CANCELLED", "RETURNED"};

    private final String rule;

    BenchmarkScenarios(String rule) {
        this.rule = rule;
    }

    public JsonNode rule() {
        return JSON.readTree(rule);
    }

    public JsonNode matching() {
        return record(30, "TR", true, 6_000, 400, "DELIVERED");
    }

    public JsonNode notMatching() {
        return record(16, "US", false, 100, 20, "CANCELLED");
    }

    /** {@code count} records from a fixed seed: the same data in every run. */
    public JsonNode[] records(int count) {
        Random random = new Random(42);
        JsonNode[] records = new JsonNode[count];
        for (int i = 0; i < count; i++) {
            records[i] = record(14 + random.nextInt(60), COUNTRIES[random.nextInt(COUNTRIES.length)],
                    random.nextBoolean(), random.nextInt(8_000), random.nextInt(500),
                    STATUSES[random.nextInt(STATUSES.length)]);
        }
        return records;
    }

    private static JsonNode record(int age, String country, boolean consent, int spent, int orderTotal,
                                   String status) {
        ObjectNode record = JSON.createObjectNode();
        record.putObject("customer").put("age", age).put("country", country).put("consent", consent)
                .put("spent", spent);
        ArrayNode orders = record.putArray("orders");
        for (int i = 0; i < 5; i++) {
            orders.addObject().put("total", i == 4 ? orderTotal : 10 * i).put("status", i == 4 ? status : "CANCELLED");
        }
        return record;
    }
}
