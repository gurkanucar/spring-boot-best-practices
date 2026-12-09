package com.gucardev.requestretryingjobrunr.order;

import com.gucardev.requestretryingjobrunr.integration.payment.CapturePaymentCall;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient.PaymentCaptured;
import com.gucardev.requestretryingjobrunr.integration.shipping.CreateShipmentCall;
import com.gucardev.requestretryingjobrunr.integration.shipping.ShippingClient.CreateShipmentRequest;
import com.gucardev.requestretryingjobrunr.integration.shipping.ShippingClient.ShipmentCreated;
import com.gucardev.requestretryingjobrunr.integration.sms.SendSmsCall;
import com.gucardev.requestretryingjobrunr.integration.sms.SmsClient.SendSmsRequest;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestCompleted;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestService;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Reacts to finished outbound calls and decides the next step:
 * payment captured → create shipment → send SMS. Every step is idempotent (state checks on the order, and
 * submit is unique per call type and order), because a completion event can be delivered more than once.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderWorkflow {

    private final OrderRepository orderRepository;
    private final OutboundRequestService outboundRequests;
    private final CreateShipmentCall createShipment;
    private final SendSmsCall sendSms;

    @EventListener
    public void on(OutboundRequestCompleted event) {
        if (!event.reference().startsWith("order:")) return;
        Long orderId = OrderService.orderId(event.reference());

        switch (event.type()) {
            case CapturePaymentCall.TYPE -> {
                if (event.succeeded()) {
                    var order = update(orderId, o -> o.paid(event.result(PaymentCaptured.class).paymentId()));
                    outboundRequests.submit(createShipment, new CreateShipmentRequest(
                            order.getOrderNumber(), order.getCustomerName(), order.getAddress()), event.reference());
                } else {
                    update(orderId, o -> o.paymentFailed(event.error()));
                }
            }
            case CreateShipmentCall.TYPE -> {
                if (event.succeeded()) {
                    var order = update(orderId, o -> o.shipped(event.result(ShipmentCreated.class).trackingNumber()));
                    outboundRequests.submit(sendSms, new SendSmsRequest(order.getPhoneNumber(),
                            "Your order " + order.getOrderNumber() + " is on its way: " + order.getTrackingNumber()),
                            event.reference());
                } else {
                    // The payment is already captured. A real system would refund it or alert a human here.
                    update(orderId, o -> o.shippingFailed(event.error()));
                }
            }
            case SendSmsCall.TYPE -> {
                if (event.succeeded()) {
                    update(orderId, Order::customerNotified);
                } else {
                    // Not critical: the order is shipped anyway, so a lost SMS is only logged.
                    log.warn("Order {}: customer could not be notified: {}", orderId, event.error());
                }
            }
            default -> log.debug("No order step for {}", event.type());
        }
    }

    private Order update(Long orderId, Consumer<Order> change) {
        var order = orderRepository.findById(orderId).orElseThrow();
        change.accept(order);
        return orderRepository.save(order);
    }
}
