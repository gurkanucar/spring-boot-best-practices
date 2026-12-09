package com.gucardev.requestretryingjobrunr.integration.sms;

import com.gucardev.requestretryingjobrunr.integration.RestClients;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** HTTP client of the SMS gateway. Usable on its own; it never retries. */
@Component
public class SmsClient {

    public record SendSmsRequest(String phoneNumber, String text) {}
    public record SmsAccepted(String messageId) {}

    private final RestClient restClient;

    public SmsClient(@Qualifier("smsRestClient") RestClient restClient) {
        this.restClient = restClient;
    }

    public SmsAccepted send(SendSmsRequest request, String idempotencyKey) {
        return RestClients.call("sms", () -> restClient.post().uri("/messages")
                .header("Idempotency-Key", idempotencyKey)
                .body(request)
                .retrieve()
                .body(SmsAccepted.class));
    }
}
