package com.gucardev.requestretryingjobrunr.integration.sms;

import com.gucardev.requestretryingjobrunr.integration.IntegrationsProperties;
import com.gucardev.requestretryingjobrunr.integration.sms.SmsClient.SendSmsRequest;
import com.gucardev.requestretryingjobrunr.integration.sms.SmsClient.SmsAccepted;
import com.gucardev.requestretryingjobrunr.outbound.OutboundCall;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SendSmsCall implements OutboundCall<SendSmsRequest, SmsAccepted> {

    public static final String TYPE = "sms.send";

    private final SmsClient client;
    private final IntegrationsProperties properties;

    @Override public String type() { return TYPE; }
    @Override public Class<SendSmsRequest> payloadType() { return SendSmsRequest.class; }
    @Override public Class<SmsAccepted> resultType() { return SmsAccepted.class; }
    @Override public int maxRetries() { return properties.sms().retries(); }

    @Override
    public SmsAccepted execute(SendSmsRequest payload, String idempotencyKey) {
        return client.send(payload, idempotencyKey);
    }
}
