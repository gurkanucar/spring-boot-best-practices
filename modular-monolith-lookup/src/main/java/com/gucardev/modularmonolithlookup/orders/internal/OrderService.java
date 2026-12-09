package com.gucardev.modularmonolithlookup.orders.internal;

import com.gucardev.modularmonolithlookup.lookup.LookupCatalog;
import com.gucardev.modularmonolithlookup.lookup.LookupItemInfo;
import com.gucardev.modularmonolithlookup.shared.ApiException;
import com.gucardev.modularmonolithlookup.shared.FieldProblem;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderService {

    static final String CITIES = "cities";
    static final String DISTRICTS = "districts";
    static final int MAX_NAME = 100;

    private final OrderRepository orders;
    private final LookupCatalog lookups;
    private final Clock clock;

    OrderService(OrderRepository orders, LookupCatalog lookups, Clock clock) {
        this.orders = orders;
        this.lookups = lookups;
        this.clock = clock;
    }

    public OrderView place(PlaceOrder command) {
        List<FieldProblem> problems = new ArrayList<>();
        String name = command.customerName() == null ? "" : command.customerName().strip();
        if (name.isEmpty()) {
            problems.add(new FieldProblem("customerName", "REQUIRED", "Required"));
        } else if (name.length() > MAX_NAME) {
            problems.add(new FieldProblem("customerName", "TOO_LONG", "At most " + MAX_NAME + " characters"));
        }
        LookupItemInfo city = pick(CITIES, "city", command.city(), true, problems);
        LookupItemInfo district = pick(DISTRICTS, "district", command.district(), false, problems);
        if (city != null && district != null && !city.value().equals(district.parentValue())) {
            problems.add(new FieldProblem("district", "WRONG_PARENT", "Not a district of " + city.value()));
        }
        if (!problems.isEmpty()) {
            throw ApiException.invalid(problems);
        }
        return orders.save(new Order(name, city.value(), city.label(),
                district == null ? null : district.value(), district == null ? null : district.label(),
                clock.instant())).view();
    }

    @Transactional(readOnly = true)
    public OrderView get(UUID id) {
        return orders.findById(id).map(Order::view)
                .orElseThrow(() -> new ApiException(OrderErrorCode.ORDER_NOT_FOUND, "Order " + id + " not found"));
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public Page<OrderView> list(int page, int size) {
        return orders.findAll(PageRequest.of(page - 1, size, Sort.by(Sort.Order.desc("createdAt"))))
                .map(Order::view);
    }

    /** An active item of {@code lookup}, or null with a problem added (or null when optional and absent). */
    private LookupItemInfo pick(String lookup, String field, String value, boolean required,
                                List<FieldProblem> problems) {
        if (value == null || value.isBlank()) {
            if (required) {
                problems.add(new FieldProblem(field, "REQUIRED", "Required"));
            }
            return null;
        }
        LookupItemInfo item = lookups.items(lookup, List.of(value)).get(value);
        if (item == null) {
            problems.add(new FieldProblem(field, "NOT_FOUND", "Not a value of " + lookup));
            return null;
        }
        if (!item.active()) {
            problems.add(new FieldProblem(field, "INACTIVE", item.label() + " can no longer be chosen"));
            return null;
        }
        return item;
    }
}
