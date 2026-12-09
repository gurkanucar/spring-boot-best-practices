package com.gucardev.modularmonolithlookup.lookup.internal;

import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** {@code cities} and {@code districts} (a child lookup), so orders can be placed right after startup. */
@Component
@ConditionalOnBooleanProperty("lookup.seed-demo-data")
class DemoData implements ApplicationRunner {

    private final LookupService lookups;
    private final LookupItemService items;
    private final JsonMapper json;

    DemoData(LookupService lookups, LookupItemService items, JsonMapper json) {
        this.lookups = lookups;
        this.items = items;
        this.json = json;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (lookups.find("cities").isPresent()) {
            return;
        }
        lookups.create(new NewLookup("cities", "Cities", null, List.of(
                new AttributeDefinition("plate", "Plate code", AttributeType.NUMBER, true),
                new AttributeDefinition("coastal", "On the coast", AttributeType.BOOLEAN, false))));
        city("istanbul", "Istanbul", 1, 34, true);
        city("ankara", "Ankara", 2, 6, false);
        city("izmir", "Izmir", 3, 35, true);

        lookups.create(new NewLookup("districts", "Districts", "cities", List.of()));
        district("kadikoy", "Kadikoy", "istanbul");
        district("besiktas", "Besiktas", "istanbul");
        district("cankaya", "Cankaya", "ankara");
        district("konak", "Konak", "izmir");
    }

    private void city(String value, String label, int order, int plate, boolean coastal) {
        items.create("cities", new NewItem(value, label, null, order,
                json.readTree("{\"plate\": %d, \"coastal\": %b}".formatted(plate, coastal))));
    }

    private void district(String value, String label, String city) {
        items.create("districts", new NewItem(value, label, city, null, null));
    }
}
