package com.gucardev.requestretryingjobrunr.integration.payment;

import com.gucardev.requestretryingjobrunr.integration.IntegrationsProperties;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient.CapturePaymentRequest;
import com.gucardev.requestretryingjobrunr.integration.payment.PaymentClient.PaymentCaptured;
import com.gucardev.requestretryingjobrunr.outbound.OutboundCall;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CapturePaymentCall implements OutboundCall<CapturePaymentRequest, PaymentCaptured> {

    public static final String TYPE = "payment.capture";

    private final PaymentClient client;
    private final IntegrationsProperties properties;

    @Override public String type() { return TYPE; }
    @Override public Class<CapturePaymentRequest> payloadType() { return CapturePaymentRequest.class; }
    @Override public Class<PaymentCaptured> resultType() { return PaymentCaptured.class; }
    @Override public int maxRetries() { return properties.payment().retries(); }

    @Override
    public PaymentCaptured execute(CapturePaymentRequest payload, String idempotencyKey) {
        return client.capture(payload, idempotencyKey);
    }
}
