package com.gucardev.modularmonolithlookup.lookup.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gucardev.modularmonolithlookup.MutableClock;
import com.gucardev.modularmonolithlookup.TestClockConfig;
import com.gucardev.modularmonolithlookup.shared.ApiException;
import com.gucardev.modularmonolithlookup.shared.CommonErrorCode;
import com.gucardev.modularmonolithlookup.shared.FieldProblem;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "lookup.seed-demo-data=false")
@Import(TestClockConfig.class)
class LookupServiceTest {

    @Autowired
    LookupService lookups;

    @Autowired
    LookupItemService items;

    @Autowired
    MutableClock clock;

    @Autowired
    JsonMapper json;

    static String code(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    static AttributeDefinition attribute(String name, AttributeType type, boolean required) {
        return new AttributeDefinition(name, name, type, required);
    }

    private static List<String> fields(Throwable e) {
        return ((ApiException) e).errors().stream().map(p -> p.field() + ":" + p.code()).toList();
    }

    @Test
    void codeMustBeLowerCaseLettersDigitsAndDashes() {
        for (String bad : new String[] {"Cities", "1cities", "c", "cities_x", "x".repeat(41)}) {
            assertThatThrownBy(() -> lookups.create(new NewLookup(bad, "Name", null, List.of())))
                    .isInstanceOfSatisfying(ApiException.class, e -> {
                        assertThat(e.code()).isEqualTo(CommonErrorCode.VALIDATION_FAILED);
                        assertThat(fields(e)).containsExactly("code:INVALID_FORMAT");
                    });
        }
    }

    @Test
    void aTakenCodeIs409() {
        String code = code("c");
        lookups.create(new NewLookup(code, "Cities", null, List.of()));
        assertThatThrownBy(() -> lookups.create(new NewLookup(code, "Again", null, List.of())))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(LookupErrorCode.LOOKUP_CODE_TAKEN));
    }

    @Test
    void parentMustExistAndTheTreeIsAtMostThreeLevels() {
        assertThatThrownBy(() -> lookups.create(new NewLookup(code("x"), "X", "missing-parent", List.of())))
                .satisfies(e -> assertThat(fields(e)).containsExactly("parentCode:NOT_FOUND"));

        String one = code("a");
        String two = code("b");
        String three = code("c");
        lookups.create(new NewLookup(one, "One", null, List.of()));
        lookups.create(new NewLookup(two, "Two", one, List.of()));
        lookups.create(new NewLookup(three, "Three", two, List.of()));
        assertThatThrownBy(() -> lookups.create(new NewLookup(code("d"), "Four", three, List.of())))
                .satisfies(e -> assertThat(fields(e)).containsExactly("parentCode:TOO_DEEP"));
    }

    @Test
    void attributeNamesAreCheckedAndUnique() {
        assertThatThrownBy(() -> lookups.create(new NewLookup(code("c"), "C", null, List.of(
                attribute("plate", AttributeType.NUMBER, false),
                attribute("plate", AttributeType.TEXT, false),
                attribute("9bad", AttributeType.TEXT, false)))))
                .satisfies(e -> assertThat(fields(e))
                        .containsExactly("attributes[1].name:DUPLICATE", "attributes[2].name:INVALID_FORMAT"));
    }

    @Test
    void changingAnAttributeToTextConvertsTheStoredValues() {
        String code = code("c");
        lookups.create(new NewLookup(code, "Cities", null, List.of(attribute("plate", AttributeType.NUMBER, false))));
        items.create(code, new NewItem("izmir", "Izmir", null, null, json.readTree("{\"plate\": 35}")));

        lookups.update(code, new LookupUpdate("Cities", List.of(attribute("plate", AttributeType.TEXT, false))));

        assertThat(items.get(code, "izmir").attributes()).containsEntry("plate", "35");
    }

    @Test
    void aSchemaTheItemsDoNotFitIs422() {
        String code = code("c");
        lookups.create(new NewLookup(code, "Cities", null, List.of()));
        items.create(code, new NewItem("izmir", "Izmir", null, null, null));
        items.create(code, new NewItem("ankara", "Ankara", null, null, null));

        assertThatThrownBy(() -> lookups.update(code,
                new LookupUpdate("Cities", List.of(attribute("plate", AttributeType.NUMBER, true)))))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo(LookupErrorCode.SCHEMA_DOES_NOT_FIT);
                    assertThat(e.code().status().value()).isEqualTo(422);
                    assertThat(e.errors()).containsExactly(new FieldProblem("attributes.plate", "ITEMS_DO_NOT_FIT",
                            "2 items do not fit the new definition"));
                });
        assertThat(lookups.get(code).attributes()).isEmpty();
    }

    @Test
    void deleteIsRefusedWhileTheLookupHasItemsOrChildren() {
        String parent = code("p");
        lookups.create(new NewLookup(parent, "Parent", null, List.of()));
        lookups.create(new NewLookup(code("k"), "Child", parent, List.of()));
        assertThatThrownBy(() -> lookups.delete(parent)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(LookupErrorCode.LOOKUP_IN_USE));

        String withItem = code("w");
        lookups.create(new NewLookup(withItem, "W", null, List.of()));
        items.create(withItem, new NewItem("x", "X", null, null, null));
        assertThatThrownBy(() -> lookups.delete(withItem)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(LookupErrorCode.LOOKUP_NOT_EMPTY));

        String empty = code("e");
        lookups.create(new NewLookup(empty, "E", null, List.of()));
        lookups.delete(empty);
        assertThatThrownBy(() -> lookups.get(empty)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(LookupErrorCode.LOOKUP_NOT_FOUND));
    }

    @Test
    void timestampsComeFromTheClock() {
        String code = code("c");
        LookupView created = lookups.create(new NewLookup(code, "Cities", null, List.of()));
        clock.advance(Duration.ofHours(2));
        LookupView renamed = lookups.update(code, new LookupUpdate("Towns", List.of()));

        assertThat(created.createdAt()).isEqualTo(created.updatedAt());
        assertThat(renamed.createdAt()).isEqualTo(created.createdAt());
        assertThat(renamed.updatedAt()).isEqualTo(created.createdAt().plus(Duration.ofHours(2)));
    }

    /** Reordering attributes changes the lookup (the order is shown), not its items: their values are the same. */
    @Test
    void reorderingAttributesLeavesTheItemsAlone() {
        String code = code("r");
        AttributeDefinition plate = attribute("plate", AttributeType.NUMBER, false);
        AttributeDefinition region = attribute("region", AttributeType.TEXT, false);
        lookups.create(new NewLookup(code, "Cities", null, List.of(plate, region)));
        ItemView created = items.create(code, new NewItem("izmir", "Izmir", null, 1,
                json.readTree("{\"plate\": 35, \"region\": \"Aegean\"}")));
        clock.advance(Duration.ofHours(1));

        LookupView reordered = lookups.update(code, new LookupUpdate("Cities", List.of(region, plate)));

        assertThat(reordered.updatedAt()).isEqualTo(created.updatedAt().plus(Duration.ofHours(1)));
        assertThat(items.get(code, "izmir").updatedAt()).isEqualTo(created.updatedAt());
    }
}
