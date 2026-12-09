package com.gucardev.requestretryingjobrunr.outbound;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs one attempt of an outbound request. Plain Spring, no JobRunr: it throws, the caller decides to retry.
 * <p>
 * No transaction spans the HTTP call: each save is its own short transaction, so a slow API never holds a
 * database connection or a lock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboundRequestExecutor {

    private final OutboundRequestRepository repository;
    private final OutboundCalls calls;
    private final JsonMapper jsonMapper;
    private final ApplicationEventPublisher events;

    public void execute(Long requestId) {
        var request = load(requestId);
        attempt(calls.get(request.getType()), request);
    }

    public int maxRetries(Long requestId) {
        return load(requestId).getMaxRetries();
    }

    public void markFailed(Long requestId, String error) {
        var request = load(requestId);
        if (request.getStatus() == OutboundRequest.Status.SUCCEEDED) return;
        request.markFailed(error);
        request = repository.save(request);
        log.warn("{} #{} FAILED: {}", request.getType(), requestId, error);
        var call = calls.get(request.getType());
        events.publishEvent(new OutboundRequestCompleted(request.getId(), request.getType(), request.getReference(),
                request.getStatus(), read(request.getPayload(), call.payloadType()), null, request.getLastError()));
    }

    private <P, R> void attempt(OutboundCall<P, R> call, OutboundRequest request) {
        P payload = read(request.getPayload(), call.payloadType());

        if (request.getStatus() == OutboundRequest.Status.SUCCEEDED) {
            // The API call succeeded earlier but a listener failed, so the job was retried: only republish.
            log.info("{} #{} already succeeded, republishing completion", call.type(), request.getId());
            publishSucceeded(request, payload, read(request.getResult(), call.resultType()));
            return;
        }

        request.recordAttempt();
        request = repository.save(request);
        log.info("{} #{}: attempt {}", call.type(), request.getId(), request.getAttempts());

        R result;
        try {
            result = call.execute(payload, request.getIdempotencyKey());
        } catch (RuntimeException e) {
            request.recordError(e.getMessage());
            repository.save(request);
            throw e;
        }

        request.markSucceeded(jsonMapper.writeValueAsString(result));
        request = repository.save(request);
        log.info("{} #{} succeeded: {}", call.type(), request.getId(), request.getResult());
        publishSucceeded(request, payload, result);
    }

    private void publishSucceeded(OutboundRequest request, Object payload, Object result) {
        events.publishEvent(new OutboundRequestCompleted(request.getId(), request.getType(), request.getReference(),
                request.getStatus(), payload, result, null));
    }

    private <T> T read(String json, Class<T> type) {
        return jsonMapper.readValue(json, type);
    }

    private OutboundRequest load(Long requestId) {
        return repository.findById(requestId)
                .orElseThrow(() -> new IllegalStateException("Outbound request " + requestId + " not found"));
    }
}
