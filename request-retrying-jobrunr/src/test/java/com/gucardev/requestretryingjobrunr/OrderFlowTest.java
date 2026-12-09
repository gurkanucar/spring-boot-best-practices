package com.gucardev.requestretryingjobrunr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gucardev.requestretryingjobrunr.integration.payment.CapturePaymentCall;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient.PaymentCaptured;
import com.gucardev.requestretryingjobrunr.integration.shipping.CreateShipmentCall;
import com.gucardev.requestretryingjobrunr.integration.shipping.ShippingClient;
import com.gucardev.requestretryingjobrunr.integration.shipping.ShippingClient.ShipmentCreated;
import com.gucardev.requestretryingjobrunr.integration.sms.SendSmsCall;
import com.gucardev.requestretryingjobrunr.integration.sms.SmsClient;
import com.gucardev.requestretryingjobrunr.integration.sms.SmsClient.SmsAccepted;
import com.gucardev.requestretryingjobrunr.order.Order;
import com.gucardev.requestretryingjobrunr.order.OrderService;
import com.gucardev.requestretryingjobrunr.order.OrderService.OrderView;
import com.gucardev.requestretryingjobrunr.outbound.ExternalCallException;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequest;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestService.OutboundRequestView;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Real JobRunr workers and storage, the three HTTP clients mocked. Every API gets 2 retries with backoff seed 1,
 * so a call has at most 3 attempts about 5 seconds apart (the poll interval).
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:order-flow-test;DB_CLOSE_DELAY=-1",
        "integrations.payment.retries=2",
        "integrations.shipping.retries=2",
        "integrations.sms.retries=2",
        "jobrunr.jobs.retry-back-off-time-seed=1",
        "jobrunr.dashboard.enabled=false"
})
class OrderFlowTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(90);

    @Autowired OrderService orderService;
    @MockitoBean PaymentClient paymentClient;
    @MockitoBean ShippingClient shippingClient;
    @MockitoBean SmsClient smsClient;

    @Test
    void eachApiRetriesItsOwnTransientFailuresAndTheFlowCompletes() {
        when(paymentClient.capture(any(), anyString()))
                .thenThrow(ExternalCallException.fromStatus("payment", 503, "maintenance"))
                .thenReturn(new PaymentCaptured("PAY-1"));
        when(shippingClient.createShipment(any(), anyString()))
                .thenThrow(ExternalCallException.retryable("shipping", "read timed out", null))
                .thenReturn(new ShipmentCreated("TRK-1"));
        when(smsClient.send(any(), anyString())).thenReturn(new SmsAccepted("SMS-1"));

        OrderView placed = place();

        await().atMost(TIMEOUT).ignoreExceptions().untilAsserted(() -> {
            var order = orderService.getOrder(placed.orderId());
            assertThat(order.status()).isEqualTo(Order.Status.SHIPPED);
            assertThat(order.paymentId()).isEqualTo("PAY-1");
            assertThat(order.trackingNumber()).isEqualTo("TRK-1");
            assertThat(order.customerNotified()).isTrue();
            assertThat(request(order, CapturePaymentCall.TYPE).attempts()).isEqualTo(2);
            assertThat(request(order, CreateShipmentCall.TYPE).attempts()).isEqualTo(2);
            assertThat(request(order, SendSmsCall.TYPE).attempts()).isEqualTo(1);
            assertThat(order.outboundRequests()).allMatch(r -> r.status() == OutboundRequest.Status.SUCCEEDED);
        });
    }

    @Test
    void nonRetryablePaymentErrorFailsTheOrderWithoutRetryOrNextSteps() throws InterruptedException {
        when(paymentClient.capture(any(), anyString()))
                .thenThrow(ExternalCallException.fromStatus("payment", 422, "card declined"));

        OrderView placed = place();

        await().atMost(TIMEOUT).ignoreExceptions().until(() ->
                orderService.getOrder(placed.orderId()).status() == Order.Status.PAYMENT_FAILED);
        Thread.sleep(7_000); // longer than one poll interval: no retry may follow
        var order = orderService.getOrder(placed.orderId());
        assertThat(order.failureReason()).contains("card declined");
        assertThat(order.outboundRequests()).hasSize(1);
        assertThat(request(order, CapturePaymentCall.TYPE).attempts()).isEqualTo(1);
        // Match on this order only: jobs of earlier tests may still run against the shared mocks.
        verify(paymentClient, times(1)).capture(argThat(r -> r.orderNumber().equals(order.orderNumber())), anyString());
        verify(shippingClient, never()).createShipment(argThat(r -> r.orderNumber().equals(order.orderNumber())),
                anyString());
    }

    @Test
    void exhaustedSmsRetriesDoNotFailAShippedOrder() {
        when(paymentClient.capture(any(), anyString())).thenReturn(new PaymentCaptured("PAY-3"));
        when(shippingClient.createShipment(any(), anyString())).thenReturn(new ShipmentCreated("TRK-3"));
        when(smsClient.send(any(), anyString())).thenThrow(ExternalCallException.fromStatus("sms", 500, "boom"));

        OrderView placed = place();

        await().atMost(TIMEOUT).ignoreExceptions().untilAsserted(() -> {
            var order = orderService.getOrder(placed.orderId());
            var sms = request(order, SendSmsCall.TYPE);
            assertThat(sms.status()).isEqualTo(OutboundRequest.Status.FAILED);
            assertThat(sms.attempts()).isEqualTo(3);
            assertThat(sms.lastError()).startsWith("Gave up after 3 attempts");
            assertThat(order.status()).isEqualTo(Order.Status.SHIPPED);
            assertThat(order.customerNotified()).isFalse();
        });
    }

    private OrderView place() {
        return orderService.placeOrder("Alice", "+90 555 000 00 00", "Main St 1", new BigDecimal("49.90"));
    }

    private static OutboundRequestView request(OrderView order, String type) {
        return order.outboundRequests().stream().filter(r -> r.type().equals(type)).findFirst().orElseThrow();
    }
}
