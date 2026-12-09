package com.gucardev.requestretryingjobrunr.outbound;

/**
 * One retryable operation on an external API, e.g. "payment.capture". Implement it once per operation and
 * register it as a Spring bean; {@link OutboundRequestService#submit} does the rest.
 *
 * @param <P> the payload: everything the call needs, stored as JSON with the request
 * @param <R> the result, stored as JSON when the call succeeds
 */
public interface OutboundCall<P, R> {

    /** Stable name, stored in the database. Renaming it orphans requests that are still pending. */
    String type();

    Class<P> payloadType();

    Class<R> resultType();

    /** Retries after the first attempt. Each operation can have its own policy. */
    int maxRetries();

    /**
     * Performs one attempt. Throw {@link ExternalCallException} for errors from the external API; any other
     * exception is treated as retryable. Must send {@code idempotencyKey}: it is the same on every attempt.
     */
    R execute(P payload, String idempotencyKey);
}
