package com.gucardev.modularmonolithlookup.orders;

import static org.assertj.core.api.Assertions.assertThat;

import com.gucardev.modularmonolithlookup.MutableClock;
import com.gucardev.modularmonolithlookup.TestClockConfig;
import com.gucardev.modularmonolithlookup.lookup.internal.ItemUpdate;
import com.gucardev.modularmonolithlookup.lookup.internal.LookupItemService;
import com.gucardev.modularmonolithlookup.orders.internal.OrderService;
import com.gucardev.modularmonolithlookup.orders.internal.OrderView;
import com.gucardev.modularmonolithlookup.orders.internal.PlaceOrder;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.json.JsonMapper;

/** The whole application with the demo data: orders against the real lookup module. */
@SpringBootTest
@Import(TestClockConfig.class)
@DirtiesContext
class OrderSnapshotTest {

    @Autowired
    OrderService orders;

    @Autowired
    LookupItemService items;

    @Autowired
    MutableClock clock;

    @Autowired
    JsonMapper json;

    @Test
    void aRenameLaterDoesNotRewriteTheOrder() {
        OrderView placed = orders.place(new PlaceOrder("Ayse", "izmir", "konak"));
        items.update("cities", "izmir", new ItemUpdate("Izmir (Smyrna)", null, 3,
                json.readTree("{\"plate\": 35}")));

        assertThat(orders.get(placed.id()).cityLabel()).isEqualTo("Izmir");
        assertThat(orders.place(new PlaceOrder("Ali", "izmir", null)).cityLabel()).isEqualTo("Izmir (Smyrna)");
    }

    @Test
    void ordersAreListedNewestFirst() {
        OrderView first = orders.place(new PlaceOrder("First", "ankara", null));
        clock.advance(Duration.ofMinutes(5));
        OrderView second = orders.place(new PlaceOrder("Second", "ankara", "cankaya"));

        assertThat(second.createdAt()).isEqualTo(first.createdAt().plus(Duration.ofMinutes(5)));
        assertThat(orders.list(1, 100).getContent()).extracting(OrderView::customerName)
                .containsSubsequence("Second", "First");
        assertThat(orders.list(1, 100).getContent().getFirst().customerName()).isEqualTo("Second");
    }
}
