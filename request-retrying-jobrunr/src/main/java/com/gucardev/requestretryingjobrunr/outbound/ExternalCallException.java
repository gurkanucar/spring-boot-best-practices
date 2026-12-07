package com.gucardev.requestretryingjobrunr.outbound;

import lombok.Getter;

/**
 * A failed call to an external API, already classified. {@code retryable} is the one decision the retry logic
 * needs:
 * <ul>
 *   <li>retryable: timeouts, connection errors, 408, 429, 5xx. Trying again later can succeed.</li>
 *   <li>not retryable: other 4xx (bad payload, auth, not found). The same request will fail the same way.</li>
 * </ul>
 */
@Getter
public class ExternalCallException extends RuntimeException {

    private final String api;
    private final boolean retryable;
    private final Integer httpStatus;

    private ExternalCallException(String api, String message, boolean retryable, Integer httpStatus, Throwable cause) {
        super(api + ": " + message, cause);
        this.api = api;
        this.retryable = retryable;
        this.httpStatus = httpStatus;
    }

    public static ExternalCallException retryable(String api, String message, Throwable cause) {
        return new ExternalCallException(api, message, true, null, cause);
    }

    public static ExternalCallException fromStatus(String api, int status, String body) {
        boolean retryable = status >= 500 || status == 408 || status == 429;
        return new ExternalCallException(api, "responded " + status + ": " + body, retryable, status, null);
    }
}
