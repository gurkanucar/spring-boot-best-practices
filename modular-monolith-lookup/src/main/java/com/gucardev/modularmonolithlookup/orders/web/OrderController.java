package com.gucardev.modularmonolithlookup.orders.web;

import com.gucardev.modularmonolithlookup.orders.internal.OrderService;
import com.gucardev.modularmonolithlookup.orders.internal.OrderView;
import com.gucardev.modularmonolithlookup.orders.internal.PlaceOrder;
import com.gucardev.modularmonolithlookup.shared.PageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
class OrderController {

    private final OrderService orders;

    OrderController(OrderService orders) {
        this.orders = orders;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    OrderView place(@RequestBody PlaceOrder body) {
        return orders.place(body);
    }

    /** Newest first. */
    @GetMapping
    PageResponse<OrderView> list(@RequestParam(defaultValue = "1") @Min(1) @Max(100_000) int page,
                                 @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return PageResponse.of(orders.list(page, size));
    }

    @GetMapping("/{id}")
    OrderView get(@PathVariable UUID id) {
        return orders.get(id);
    }
}
