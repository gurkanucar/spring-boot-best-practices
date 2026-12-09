package com.gucardev.requestretryingjobrunr.order;

import com.gucardev.requestretryingjobrunr.integration.payment.CapturePaymentCall;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient.CapturePaymentRequest;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestService;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestService.OutboundRequestView;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class OrderService {

    public record OrderView(Long orderId, String orderNumber, Order.Status status, String paymentId,
                            String trackingNumber, boolean customerNotified, String failureReason,
                            Instant createdAt, List<OutboundRequestView> outboundRequests) {}

    private final OrderRepository orderRepository;
    private final OutboundRequestService outboundRequests;
    private final CapturePaymentCall capturePayment;

    /** Saves the order and asks for the first external call. The rest of the flow is in OrderWorkflow. */
    public OrderView placeOrder(String customerName, String phoneNumber, String address, BigDecimal amount) {
        String orderNumber = "ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        var order = orderRepository.save(Order.place(orderNumber, customerName, phoneNumber, address, amount));
        outboundRequests.submit(capturePayment,
                new CapturePaymentRequest(orderNumber, amount, "EUR"), reference(order.getId()));
        return getOrder(order.getId());
    }

    public OrderView getOrder(Long orderId) {
        var order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
        return new OrderView(order.getId(), order.getOrderNumber(), order.getStatus(), order.getPaymentId(),
                order.getTrackingNumber(), order.isCustomerNotified(), order.getFailureReason(),
                order.getCreatedAt(), outboundRequests.findByReference(reference(orderId)));
    }

    static String reference(Long orderId) {
        return "order:" + orderId;
    }

    static Long orderId(String reference) {
        return Long.valueOf(reference.substring("order:".length()));
    }
}
