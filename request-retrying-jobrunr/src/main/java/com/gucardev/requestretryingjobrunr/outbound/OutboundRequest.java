package com.gucardev.requestretryingjobrunr.outbound;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One call we owe an external API. The payload lives here, not in the JobRunr job: the job only carries the id.
 * {@code (type, reference)} is unique, so asking for the same call for the same business object twice is a no-op.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"type", "reference"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboundRequest {

    public enum Status { PENDING, SUCCEEDED, FAILED }

    private static final int MAX_ERROR_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false)
    private String type;

    /** The business object this call belongs to, e.g. "order:42". */
    @Column(nullable = false)
    private String reference;

    @Column(nullable = false, length = 10_000)
    private String payload;

    @Column(length = 10_000)
    private String result;

    /** Sent on every attempt, so the external API can recognise a retry of a request it already processed. */
    @Column(nullable = false, unique = true)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private int attempts;
    private int maxRetries;

    @Column(length = MAX_ERROR_LENGTH)
    private String lastError;

    private Instant createdAt;
    private Instant completedAt;

    static OutboundRequest create(String type, String reference, String payload, int maxRetries) {
        var request = new OutboundRequest();
        request.type = type;
        request.reference = reference;
        request.payload = payload;
        request.maxRetries = maxRetries;
        request.idempotencyKey = UUID.randomUUID().toString();
        request.status = Status.PENDING;
        request.createdAt = Instant.now();
        return request;
    }

    void recordAttempt() {
        attempts++;
    }

    void recordError(String error) {
        lastError = truncate(error);
    }

    void markSucceeded(String result) {
        this.status = Status.SUCCEEDED;
        this.result = result;
        this.lastError = null;
        this.completedAt = Instant.now();
    }

    void markFailed(String error) {
        this.status = Status.FAILED;
        this.lastError = truncate(error);
        this.completedAt = Instant.now();
    }

    private static String truncate(String error) {
        if (error == null || error.length() <= MAX_ERROR_LENGTH) return error;
        return error.substring(0, MAX_ERROR_LENGTH);
    }
}
