package com.gucardev.requestretryingjobrunr.jobrunr;

import org.jobrunr.JobRunrException;

/**
 * Fails the job without any retry. JobRunr's RetryFilter skips retries when the job threw a JobRunrException
 * created with {@code doNotRetry = true}; the job goes straight to FAILED in the dashboard.
 */
public class DoNotRetryException extends JobRunrException {

    public DoNotRetryException(String message, Throwable cause) {
        super(message, true, cause);
    }
}
