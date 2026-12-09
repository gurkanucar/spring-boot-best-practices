package com.gucardev.requestretryingjobrunr.outbound;

import com.gucardev.requestretryingjobrunr.jobrunr.OutboundJobScheduler;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboundRequestService {

    public record OutboundRequestView(Long id, String type, String reference, OutboundRequest.Status status,
                                      int attempts, int maxRetries, String lastError, String result,
                                      Instant createdAt, Instant completedAt) {
        static OutboundRequestView of(OutboundRequest r) {
            return new OutboundRequestView(r.getId(), r.getType(), r.getReference(), r.getStatus(), r.getAttempts(),
                    r.getMaxRetries(), r.getLastError(), r.getResult(), r.getCreatedAt(), r.getCompletedAt());
        }
    }

    private final OutboundRequestRepository repository;
    private final OutboundJobScheduler jobScheduler;
    private final JsonMapper jsonMapper;

    /**
     * Stores the call and schedules it. Idempotent per {@code (call type, reference)}: a second submit returns the
     * existing request, and only re-schedules it if it is still pending (the job id is fixed, so that is a no-op
     * when the job exists).
     */
    public <P> OutboundRequestView submit(OutboundCall<P, ?> call, P payload, String reference) {
        var existing = repository.findByTypeAndReference(call.type(), reference);
        if (existing.isPresent()) return scheduleIfPending(existing.get());

        var request = OutboundRequest.create(call.type(), reference, jsonMapper.writeValueAsString(payload),
                call.maxRetries());
        try {
            request = repository.save(request);
        } catch (DataIntegrityViolationException e) {
            // Two submits raced; the other one won.
            return scheduleIfPending(repository.findByTypeAndReference(call.type(), reference).orElseThrow());
        }
        // Committed before the job is stored: JobRunr OSS does not join a Spring transaction (see README).
        jobScheduler.schedule(request.getId(), request.getType(), request.getMaxRetries());
        log.info("Submitted {} #{} for {}", request.getType(), request.getId(), reference);
        return OutboundRequestView.of(request);
    }

    public List<OutboundRequestView> findByReference(String reference) {
        return repository.findByReferenceOrderById(reference).stream().map(OutboundRequestView::of).toList();
    }

    public List<OutboundRequestView> findAll() {
        return repository.findAll().stream().map(OutboundRequestView::of).toList();
    }

    private OutboundRequestView scheduleIfPending(OutboundRequest request) {
        if (request.getStatus() == OutboundRequest.Status.PENDING) {
            jobScheduler.schedule(request.getId(), request.getType(), request.getMaxRetries());
        }
        return OutboundRequestView.of(request);
    }
}
