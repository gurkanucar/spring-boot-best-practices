package com.gucardev.requestretryingjobrunr.outbound;

/**
 * Published (synchronously, inside the job) when a request reaches SUCCEEDED or FAILED. Business code listens to
 * it to take the next step. A listener that throws makes the job fail and retry; the retry does not call the API
 * again, it only republishes this event, so listeners must be idempotent.
 */
public record OutboundRequestCompleted(Long requestId, String type, String reference,
                                       OutboundRequest.Status status, Object payload, Object result, String error) {

    public boolean succeeded() {
        return status == OutboundRequest.Status.SUCCEEDED;
    }

    @SuppressWarnings("unchecked")
    public <T> T payload(Class<T> type) {
        return (T) payload;
    }

    @SuppressWarnings("unchecked")
    public <T> T result(Class<T> type) {
        return (T) result;
    }
}
