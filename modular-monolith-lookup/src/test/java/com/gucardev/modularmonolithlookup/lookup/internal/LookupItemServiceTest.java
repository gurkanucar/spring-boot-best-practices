package com.gucardev.modularmonolithlookup.lookup.internal;

import static com.gucardev.modularmonolithlookup.lookup.internal.LookupServiceTest.attribute;
import static com.gucardev.modularmonolithlookup.lookup.internal.LookupServiceTest.code;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gucardev.modularmonolithlookup.lookup.LookupCatalog;
import com.gucardev.modularmonolithlookup.lookup.LookupItemInfo;
import com.gucardev.modularmonolithlookup.shared.ApiException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "lookup.seed-demo-data=false")
class LookupItemServiceTest {

    @Autowired
    LookupService lookups;

    @Autowired
    LookupItemService items;

    @Autowired
    LookupCatalog catalog;

    @Autowired
    JsonMapper json;

    String cities;
    String districts;

    @BeforeEach
    void lookups() {
        cities = code("cities");
        districts = code("districts");
        lookups.create(new NewLookup(cities, "Cities", null, List.of(
                attribute("plate", AttributeType.NUMBER, true),
                attribute("coastal", AttributeType.BOOLEAN, false),
                attribute("founded", AttributeType.DATE, false))));
        lookups.create(new NewLookup(districts, "Districts", cities, List.of()));
        items.create(cities, new NewItem("izmir", "Izmir", null, 2, json.readTree("{\"plate\": 35}")));
        items.create(cities, new NewItem("ankara", "Ankara", null, 1, json.readTree("{\"plate\": 6}")));
    }

    private static List<String> problems(Throwable e) {
        return ((ApiException) e).errors().stream().map(p -> p.field() + ":" + p.code()).toList();
    }

    @Test
    void attributesAreCheckedAgainstTheSchema() {
        assertThatThrownBy(() -> items.create(cities, new NewItem("bursa", "Bursa", null, null, json.readTree("""
                {"plate": "16", "coastal": "yes", "founded": "2026-02-30", "mayor": "x"}"""))))
                .satisfies(e -> assertThat(problems(e)).containsExactlyInAnyOrder(
                        "attributes.mayor:UNKNOWN_FIELD", "attributes.plate:INVALID_TYPE",
                        "attributes.coastal:INVALID_TYPE", "attributes.founded:INVALID_TYPE"));
        assertThatThrownBy(() -> items.create(cities, new NewItem("bursa", "Bursa", null, null, null)))
                .satisfies(e -> assertThat(problems(e)).containsExactly("attributes.plate:REQUIRED"));
    }

    @Test
    void parentValueIsRequiredExactlyWhenTheLookupHasAParent() {
        assertThatThrownBy(() -> items.create(districts, new NewItem("konak", "Konak", null, null, null)))
                .satisfies(e -> assertThat(problems(e)).containsExactly("parentValue:REQUIRED"));
        assertThatThrownBy(() -> items.create(districts, new NewItem("konak", "Konak", "atlantis", null, null)))
                .satisfies(e -> assertThat(problems(e)).containsExactly("parentValue:NOT_FOUND"));
        assertThatThrownBy(() -> items.create(cities, new NewItem("x", "X", "izmir", null,
                json.readTree("{\"plate\": 1}"))))
                .satisfies(e -> assertThat(problems(e)).containsExactly("parentValue:MUST_BE_EMPTY"));

        assertThat(items.create(districts, new NewItem("konak", "Konak", "izmir", null, null)).parentValue())
                .isEqualTo("izmir");
    }

    @Test
    void valueIsAUrlSafeKey() {
        for (String bad : new String[] {"a/b", "a%20", "a?b", "a#b", "a\\b", "a;b", "a\nb", " "}) {
            assertThatThrownBy(() -> items.create(cities, new NewItem(bad, "X", null, null,
                    json.readTree("{\"plate\": 1}"))))
                    .as(bad).satisfies(e -> assertThat(problems(e)).hasSize(1).first().asString().startsWith("value:"));
        }
    }

    @Test
    void aDuplicateValueIs409() {
        assertThatThrownBy(() -> items.create(cities, new NewItem("izmir", "Again", null, null,
                json.readTree("{\"plate\": 35}"))))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(LookupErrorCode.ITEM_VALUE_TAKEN));
    }

    @Test
    void deactivatingKeepsTheItemAndTheCatalogStillReturnsIt() {
        items.deactivate(cities, "izmir");

        assertThat(items.list(cities, null, true, null, 1, 20).map(ItemView::value)).containsExactly("ankara");
        assertThat(items.list(cities, null, false, null, 1, 20).map(ItemView::value)).containsExactly("izmir");
        assertThat(catalog.items(cities, List.of("izmir", "ankara", "nowhere")))
                .containsOnlyKeys("izmir", "ankara")
                .containsEntry("izmir", new LookupItemInfo("izmir", "Izmir", null, false));
        assertThat(catalog.items("no-such-lookup", List.of("izmir"))).isEmpty();
    }

    @Test
    void listIsOrderedFilteredAndSearchedCaseInsensitively() {
        items.create(cities, new NewItem("percent", "100% City", null, 3, json.readTree("{\"plate\": 99}")));

        assertThat(items.list(cities, null, null, null, 1, 20).map(ItemView::value))
                .containsExactly("ankara", "izmir", "percent");
        assertThat(items.list(cities, null, null, "IZM", 1, 20).map(ItemView::value)).containsExactly("izmir");
        assertThat(items.list(cities, null, null, "%", 1, 20).map(ItemView::value)).containsExactly("percent");
        assertThat(items.list(cities, null, null, "ankara", 1, 20).map(ItemView::value)).containsExactly("ankara");

        items.create(districts, new NewItem("konak", "Konak", "izmir", null, null));
        items.create(districts, new NewItem("cankaya", "Cankaya", "ankara", null, null));
        assertThat(items.list(districts, "izmir", null, null, 1, 20).map(ItemView::value)).containsExactly("konak");
    }

    @Test
    void updateReplacesLabelOrderAndAttributes() {
        ItemView updated = items.update(cities, "izmir", new ItemUpdate("Izmir (Smyrna)", null, 0,
                json.readTree("{\"plate\": 35, \"coastal\": true}")));

        assertThat(updated.label()).isEqualTo("Izmir (Smyrna)");
        assertThat(updated.attributes()).containsEntry("plate", 35).containsEntry("coastal", true);
        assertThat(items.list(cities, null, null, null, 1, 20).map(ItemView::value)).first().isEqualTo("izmir");
    }
}
