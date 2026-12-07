package com.gucardev.requestretryingjobrunr.jobrunr;

import com.gucardev.requestretryingjobrunr.outbound.ExternalCallException;
import com.gucardev.requestretryingjobrunr.outbound.OutboundRequestExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jobrunr.jobs.context.JobContext;
import org.springframework.stereotype.Component;

/**
 * The one JobRunr entry point for every outbound call, whatever the API. The retry policy lives here:
 * <ul>
 *   <li>retryable failure: rethrow, JobRunr reschedules the job with exponential backoff;</li>
 *   <li>non-retryable failure: mark the request FAILED and stop retries with {@link DoNotRetryException};</li>
 *   <li>retryable failure on the last allowed attempt: mark the request FAILED, then rethrow.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboundJobs {

    private final OutboundRequestExecutor executor;

    public void execute(Long requestId, JobContext jobContext) {
        // Failures recorded before this run. Retry number N runs with N earlier failures.
        int previousFailures = jobContext.amountOfFailures();
        try {
            executor.execute(requestId);
        } catch (RuntimeException e) {
            if (e instanceof ExternalCallException ex && !ex.isRetryable()) {
                executor.markFailed(requestId, ex.getMessage());
                throw new DoNotRetryException("Not retryable: " + ex.getMessage(), ex);
            }
            // Anything else (retryable API error, database hiccup, bug) goes to JobRunr's retry.
            if (previousFailures >= executor.maxRetries(requestId)) {
                // JobRunr will not schedule another retry after this failure. In OSS a JobFilter cannot be a
                // Spring bean, so "after the last retry" is detected here instead of in onFailedAfterRetries().
                executor.markFailed(requestId, "Gave up after " + (previousFailures + 1) + " attempts: "
                        + e.getMessage());
            } else {
                log.warn("Outbound request #{} attempt {} failed, JobRunr will retry: {}",
                        requestId, previousFailures + 1, e.getMessage());
            }
            throw e;
        }
    }
}
