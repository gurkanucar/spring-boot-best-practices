package com.gucardev.requestretryingjobrunr.integration.payment;

import com.gucardev.requestretryingjobrunr.integration.RestClients;
import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** HTTP client of the payment provider. Usable on its own; it never retries. */
@Component
public class PaymentClient {

    public record CapturePaymentRequest(String orderNumber, BigDecimal amount, String currency) {}
    public record PaymentCaptured(String paymentId) {}

    private final RestClient restClient;

    public PaymentClient(@Qualifier("paymentRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public PaymentCaptured capture(CapturePaymentRequest request, String idempotencyKey) {
        return RestClients.call("payment", () -> restClient.post().uri("/captures")
                .header("Idempotency-Key", idempotencyKey)
                .body(request)
                .retrieve()
                .body(PaymentCaptured.class));
    }
}
