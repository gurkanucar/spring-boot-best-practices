package com.gucardev.requestretryingjobrunr.jobrunr;

import static org.jobrunr.scheduling.JobBuilder.aJob;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jobrunr.jobs.context.JobContext;
import org.jobrunr.scheduling.JobScheduler;
import org.springframework.stereotype.Component;

/** The only class that calls JobRunr's JobScheduler. */
@Component
@RequiredArgsConstructor
public class OutboundJobScheduler {

    private final JobScheduler jobScheduler;

    public UUID schedule(Long requestId, String type, int maxRetries) {
        return jobScheduler.create(aJob()
                // Same request, same job id: scheduling it twice does not create a second job.
                .withId(UUID.nameUUIDFromBytes(("outbound:" + requestId).getBytes(StandardCharsets.UTF_8)))
                .withName(type + " #" + requestId)
                .withLabels(type)
                // Per call type: a payment can get 8 retries, an SMS 3. JobRunr counts and backs off.
                .withAmountOfRetries(maxRetries)
                // JobContext.Null is a placeholder: JobRunr injects the real context when the job runs.
                .<OutboundJobs>withJobLambda(j -> j.execute(requestId, JobContext.Null))).asUUID();
    }
}
