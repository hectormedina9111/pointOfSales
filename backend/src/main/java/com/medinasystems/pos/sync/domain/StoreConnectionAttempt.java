package com.medinasystems.pos.sync.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.medinasystems.pos.shared.AuditableEntity;

/**
 * Store side only: the connection request the store is working on, with the secret it sends to the central node. The
 * secret lives only in this database. There is at most one row; it is deleted once the store is connected.
 */
@Entity
@Table(name = "store_connection_attempt")
public class StoreConnectionAttempt extends AuditableEntity {

    /** NOT_SENT: still to send. PENDING: sent and waiting. REJECTED: the central node rejected it. */
    public enum Status {
        NOT_SENT,
        PENDING,
        REJECTED
    }

    /** Longest message kept as the last error. */
    private static final int MAX_ERROR_LENGTH = 300;

    @Column(name = "request_id")
    private Long requestId;

    @Column(name = "request_key", nullable = false, length = 100)
    private String requestKey;

    @Column(name = "verification_code", nullable = false, length = 8)
    private String verificationCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Status status;

    @Column(name = "reject_reason", length = 300)
    private String rejectReason;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "last_error", length = 300)
    private String lastError;

    protected StoreConnectionAttempt() {
    }

    /** A new request that has not been sent yet. */
    public StoreConnectionAttempt(String requestKey, String verificationCode) {
        this.requestKey = requestKey;
        this.verificationCode = verificationCode;
        this.status = Status.NOT_SENT;
    }

    /** The central node recorded the request. The first check is due 30 seconds later. */
    public void markSent(long requestId, Instant now) {
        this.requestId = requestId;
        this.status = Status.PENDING;
        this.sentAt = now;
        this.lastCheckedAt = now;
        this.lastError = null;
        this.rejectReason = null;
    }

    /** The central node answered that the request is still pending. */
    public void markChecked(Instant now) {
        this.lastCheckedAt = now;
        this.lastError = null;
    }

    /** The central node rejected the request. Nothing is sent again until the store makes a new one. */
    public void markRejected(String reason, Instant now) {
        this.status = Status.REJECTED;
        this.rejectReason = cut(reason);
        this.lastCheckedAt = now;
        this.lastError = null;
    }

    /** The request could not be sent or checked; it stays as it was and is tried again. */
    public void markError(String code, Instant now) {
        this.lastCheckedAt = now;
        this.lastError = cut(code);
    }

    /** The central node no longer knows the request: it is sent again with the same secret. */
    public void markNotSent(String code, Instant now) {
        this.status = Status.NOT_SENT;
        this.requestId = null;
        this.sentAt = null;
        this.lastCheckedAt = now;
        this.lastError = cut(code);
    }

    private static String cut(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }

    public Long getRequestId() {
        return requestId;
    }

    public String getRequestKey() {
        return requestKey;
    }

    public String getVerificationCode() {
        return verificationCode;
    }

    public Status getStatus() {
        return status;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public Instant getSentAt() {
        return sentAt;
    }

    public Instant getLastCheckedAt() {
        return lastCheckedAt;
    }

    public String getLastError() {
        return lastError;
    }
}
