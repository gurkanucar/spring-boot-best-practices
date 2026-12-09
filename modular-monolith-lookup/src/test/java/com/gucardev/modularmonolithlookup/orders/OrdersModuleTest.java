package com.gucardev.modularmonolithlookup.orders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gucardev.modularmonolithlookup.lookup.LookupCatalog;
import com.gucardev.modularmonolithlookup.lookup.LookupInfo;
import com.gucardev.modularmonolithlookup.lookup.LookupItemInfo;
import com.gucardev.modularmonolithlookup.orders.internal.OrderService;
import com.gucardev.modularmonolithlookup.orders.internal.OrderView;
import com.gucardev.modularmonolithlookup.orders.internal.PlaceOrder;
import com.gucardev.modularmonolithlookup.shared.ApiException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.ApplicationModuleTest;

/**
 * The orders module started on its own: the lookup module is not in this context at all, and
 * {@link LookupCatalog} - the only thing orders uses from it - is a fake.
 */
@ApplicationModuleTest
@Import(OrdersModuleTest.FakeCatalog.class)
class OrdersModuleTest {

    @TestConfiguration
    static class FakeCatalog {

        @Bean
        LookupCatalog lookupCatalog() {
            Map<String, List<LookupItemInfo>> data = Map.of(
                    "cities", List.of(new LookupItemInfo("izmir", "Izmir", null, true),
                            new LookupItemInfo("smyrna", "Smyrna", null, false)),
                    "districts", List.of(new LookupItemInfo("konak", "Konak", "izmir", true),
                            new LookupItemInfo("cankaya", "Cankaya", "ankara", true)));
            return new LookupCatalog() {
                @Override
                public Optional<LookupInfo> lookup(String code) {
                    return data.containsKey(code) ? Optional.of(new LookupInfo(code, code, null)) : Optional.empty();
                }

                @Override
                public Map<String, LookupItemInfo> items(String code, Collection<String> values) {
                    return data.getOrDefault(code, List.of()).stream().filter(i -> values.contains(i.value()))
                            .collect(Collectors.toMap(LookupItemInfo::value, Function.identity()));
                }
            };
        }
    }

    @Autowired
    OrderService orders;

    private static List<String> problems(Throwable e) {
        return ((ApiException) e).errors().stream().map(p -> p.field() + ":" + p.code()).toList();
    }

    @Test
    void anOrderStoresTheLabelsItWasPlacedWith() {
        OrderView order = orders.place(new PlaceOrder("Ayse", "izmir", "konak"));

        assertThat(order.city()).isEqualTo("izmir");
        assertThat(order.cityLabel()).isEqualTo("Izmir");
        assertThat(order.districtLabel()).isEqualTo("Konak");
        assertThat(orders.get(order.id())).isEqualTo(order);
    }

    @Test
    void theCityMustBeAnActiveCity() {
        assertThatThrownBy(() -> orders.place(new PlaceOrder("Ayse", "atlantis", null)))
                .satisfies(e -> assertThat(problems(e)).containsExactly("city:NOT_FOUND"));
        assertThatThrownBy(() -> orders.place(new PlaceOrder("Ayse", "smyrna", null)))
                .satisfies(e -> assertThat(problems(e)).containsExactly("city:INACTIVE"));
        assertThatThrownBy(() -> orders.place(new PlaceOrder(" ", null, null)))
                .satisfies(e -> assertThat(problems(e)).containsExactly("customerName:REQUIRED", "city:REQUIRED"));
    }

    @Test
    void theDistrictMustBelongToTheCity() {
        assertThatThrownBy(() -> orders.place(new PlaceOrder("Ayse", "izmir", "cankaya")))
                .satisfies(e -> assertThat(problems(e)).containsExactly("district:WRONG_PARENT"));
        assertThatThrownBy(() -> orders.place(new PlaceOrder("Ayse", "izmir", "nowhere")))
                .satisfies(e -> assertThat(problems(e)).containsExactly("district:NOT_FOUND"));
    }
}
