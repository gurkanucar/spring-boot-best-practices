package com.gucardev.requestretryingjobrunr.order;

import com.gucardev.requestretryingjobrunr.order.OrderService.OrderView;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestService;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestService.OutboundRequestView;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class OrderController {

    public record PlaceOrder(String customerName, String phoneNumber, String address, BigDecimal amount) {}

    private final OrderService orderService;
    private final OutboundRequestService outboundRequestService;

    /** Returns at once: payment, shipping and SMS calls happen in background jobs, with retries. */
    @PostMapping("/api/orders")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OrderView place(@RequestBody PlaceOrder request) {
        return orderService.placeOrder(request.customerName(), request.phoneNumber(), request.address(),
                request.amount());
    }

    @GetMapping("/api/orders/{orderId}")
    public OrderView get(@PathVariable Long orderId) {
        return orderService.getOrder(orderId);
    }

    @GetMapping("/api/outbound-requests")
    public List<OutboundRequestView> outboundRequests() {
        return outboundRequestService.findAll();
    }
}
