package com.medinasystems.pos.sync.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.medinasystems.pos.shared.AuditableEntity;
import com.medinasystems.pos.shared.BusinessConflictException;

/**
 * A request by a store to connect to the central node. The store sends it with no credentials; the administrator
 * approves or rejects it. Only the hash of the store's secret is kept. Requests are never deleted.
 */
@Entity
@Table(name = "store_connection_request")
public class StoreConnectionRequest extends AuditableEntity {

    @Column(name = "request_key_hash", nullable = false, unique = true, length = 64)
    private String requestKeyHash;

    @Column(name = "node_number", nullable = false)
    private short nodeNumber;

    @Column(length = 120)
    private String hostname;

    @Column(name = "ip_address", length = 64)
    private String ipAddress;

    @Column(name = "app_version", length = 40)
    private String appVersion;

    @Column(name = "verification_code", nullable = false, length = 8)
    private String verificationCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ConnectionRequestStatus status;

    @Column(name = "store_node_id")
    private Long storeNodeId;

    @Column(name = "replaces_active_node", nullable = false)
    private boolean replacesActiveNode;

    @Column(name = "decided_by")
    private Long decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "reject_reason", length = 300)
    private String rejectReason;

    @Column(name = "collected_at")
    private Instant collectedAt;

    protected StoreConnectionRequest() {
    }

    public StoreConnectionRequest(String requestKeyHash, int nodeNumber, String hostname, String ipAddress,
                                  String appVersion, String verificationCode) {
        this.requestKeyHash = requestKeyHash;
        this.nodeNumber = (short) nodeNumber;
        this.hostname = cut(hostname, 120);
        this.ipAddress = cut(ipAddress, 64);
        this.appVersion = cut(appVersion, 40);
        this.verificationCode = verificationCode;
        this.status = ConnectionRequestStatus.PENDING;
        this.replacesActiveNode = false;
    }

    /**
     * Approves the request for the store node. The caller has created or found the node and checked the branch.
     *
     * @throws BusinessConflictException CONNECTION_REQUEST_NOT_PENDING when the request is not pending
     */
    public void approve(long decidedBy, long storeNodeId, boolean replacesActiveNode, Instant now) {
        requirePending();
        this.status = ConnectionRequestStatus.APPROVED;
        this.decidedBy = decidedBy;
        this.decidedAt = now;
        this.storeNodeId = storeNodeId;
        this.replacesActiveNode = replacesActiveNode;
    }

    /**
     * Rejects a pending request on the administrator's decision.
     *
     * @throws BusinessConflictException CONNECTION_REQUEST_NOT_PENDING when the request is not pending
     */
    public void reject(long decidedBy, String reason, Instant now) {
        requirePending();
        this.status = ConnectionRequestStatus.REJECTED;
        this.decidedBy = decidedBy;
        this.decidedAt = now;
        this.rejectReason = cut(reason, 300);
    }

    /**
     * Ends a request without a decision of the administrator: a newer request of the same store number replaced it
     * (pending), or the store was revoked before it collected (approved). Keeps who approved it, if anyone.
     */
    public void expire(String reason, Instant now) {
        if (status != ConnectionRequestStatus.PENDING && status != ConnectionRequestStatus.APPROVED) {
            throw new BusinessConflictException("CONNECTION_REQUEST_NOT_PENDING", "The connection request is not pending");
        }
        this.status = ConnectionRequestStatus.REJECTED;
        this.decidedAt = now;
        this.rejectReason = reason;
    }

    /** The store collected its credentials. Only an approved request can be collected, and only once. */
    public void collect(Instant now) {
        if (status != ConnectionRequestStatus.APPROVED) {
            throw new IllegalStateException("Only an approved connection request can be collected");
        }
        this.status = ConnectionRequestStatus.COLLECTED;
        this.collectedAt = now;
    }

    public boolean isPending() {
        return status == ConnectionRequestStatus.PENDING;
    }

    private void requirePending() {
        if (status != ConnectionRequestStatus.PENDING) {
            throw new BusinessConflictException("CONNECTION_REQUEST_NOT_PENDING", "The connection request is not pending");
        }
    }

    private static String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    public String getRequestKeyHash() {
        return requestKeyHash;
    }

    public int getNodeNumber() {
        return nodeNumber;
    }

    public String getHostname() {
        return hostname;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public String getAppVersion() {
        return appVersion;
    }

    public String getVerificationCode() {
        return verificationCode;
    }

    public ConnectionRequestStatus getStatus() {
        return status;
    }

    public Long getStoreNodeId() {
        return storeNodeId;
    }

    public boolean isReplacesActiveNode() {
        return replacesActiveNode;
    }

    public Long getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public Instant getCollectedAt() {
        return collectedAt;
    }
}
