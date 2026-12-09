package com.gucardev.requestretryingjobrunr.integration;

import com.gucardev.requestretryingjobrunr.outbound.ExternalCallException;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Shared error handling for every external API client, so all of them classify failures the same way. */
public final class RestClients {

    private RestClients() {}

    /**
     * Always set timeouts on an outbound client. Without a read timeout a hung API blocks a JobRunr worker
     * forever, and the job is never retried because it never fails.
     */
    public static RestClient create(RestClient.Builder builder, String api, IntegrationsProperties.Api properties) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        return withErrorHandling(builder.clone().baseUrl(properties.baseUrl()).requestFactory(requestFactory), api)
                .build();
    }

    /** Turns every 4xx/5xx response into an {@link ExternalCallException}. */
    public static RestClient.Builder withErrorHandling(RestClient.Builder builder, String api) {
        return builder.defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
            String body = StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
            throw ExternalCallException.fromStatus(api, response.getStatusCode().value(), body);
        });
    }

    /**
     * Runs a call and turns I/O problems into a retryable {@link ExternalCallException}. A read timeout can surface
     * as ResourceAccessException or, while the body is read, as a plain RestClientException, so catch the parent.
     * The API may or may not have processed the request: that is why every attempt carries the same idempotency
     * key, and why retrying is safe.
     */
    public static <T> T call(String api, Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientException e) {
            throw ExternalCallException.retryable(api, "call failed: " + e.getMessage(), e);
        }
    }
}
