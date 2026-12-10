package com.medinasystems.pos.sync.domain;

import java.time.Duration;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import com.medinasystems.pos.shared.AuditableEntity;
import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * A store registered in the central node. The central node is not a row here: it is node 0, with
 * ids 1 to 999 999 999, fixed in the code. Store N gets the ids from N x 1 000 000 000 + 1 up to
 * N x 1 000 000 000 + 999 999 999.
 *
 * <p>The permanent store token is kept only as a SHA-256 hash. It is issued when the store collects its approved
 * connection request (see {@link #issueCredential}). Revoking a store releases its branch, so a replacement store
 * can be registered for it.
 */
@Entity
@Table(name = "store_node")
public class StoreNode extends AuditableEntity {

    /** Ids available to each store: 999 999 999 plus the first id of the range. */
    public static final long RANGE_SIZE = 1_000_000_000L;
    /** Node numbers are stored as SMALLINT. */
    public static final int MAX_NODE_NUMBER = Short.MAX_VALUE;
    /** A store whose last heartbeat is older than this is shown as out of sync. */
    static final Duration CONNECTED_WINDOW = Duration.ofMinutes(2);

    @Column(name = "node_number", nullable = false, unique = true)
    private short nodeNumber;

    @Column(name = "branch_id", unique = true)
    private Long branchId;

    @Column(name = "id_range_start", nullable = false)
    private long idRangeStart;

    @Column(name = "id_range_end", nullable = false)
    private long idRangeEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private StoreNodeStatus status;

    @Column(name = "credential_hash", length = 64, unique = true)
    private String credentialHash;

    @Column(name = "activated_at")
    private Instant activatedAt;

    @Column(name = "credential_revoked_at")
    private Instant credentialRevokedAt;

    @Column(name = "last_heartbeat_at")
    private Instant lastHeartbeatAt;

    @Column(name = "last_download_version")
    private Long lastDownloadVersion;

    @Column(name = "last_upload_at")
    private Instant lastUploadAt;

    @Column(name = "app_version", length = 20)
    private String appVersion;

    @Column(name = "pending_upload_count", nullable = false)
    private int pendingUploadCount;

    @Column(name = "oldest_pending_at")
    private Instant oldestPendingAt;

    protected StoreNode() {
    }

    /** A new store, not connected yet. The branch is optional. */
    public StoreNode(int nodeNumber, Long branchId) {
        if (nodeNumber < 1 || nodeNumber > MAX_NODE_NUMBER) {
            throw new IllegalArgumentException("Store node number must be between 1 and " + MAX_NODE_NUMBER);
        }
        this.nodeNumber = (short) nodeNumber;
        this.branchId = branchId;
        this.idRangeStart = nodeNumber * RANGE_SIZE + 1;
        this.idRangeEnd = nodeNumber * RANGE_SIZE + RANGE_SIZE - 1;
        this.status = StoreNodeStatus.PENDING;
    }

    /**
     * Issues the permanent token of the store and returns it in clear; only its hash is kept. It is issued once, when
     * the approved store collects its connection. For a replacement this is a new token, so the previous installation
     * stops working.
     *
     * @throws BusinessRuleException STORE_REVOKED when the store was revoked
     */
    public String issueCredential(Instant now) {
        if (isRevoked()) {
            throw new BusinessRuleException("STORE_REVOKED", "The store was revoked and cannot be activated again");
        }
        String token = StoreTokens.newStoreToken();
        this.credentialHash = StoreTokens.sha256Hex(token);
        this.activatedAt = now;
        this.status = StoreNodeStatus.ACTIVE;
        return token;
    }

    /**
     * A replacement for this active store was approved: its current credential stops working at once, so the old
     * installation can no longer sync. The store waits, pending, until the new installation collects its credential.
     */
    public void suspendCredential() {
        this.credentialHash = null;
        this.status = StoreNodeStatus.PENDING;
    }

    /**
     * Revokes the store: its credential stops working and its branch is released, so another store can take
     * it. Revoking twice does nothing.
     */
    public void revoke(Instant now) {
        if (isRevoked()) {
            return;
        }
        this.credentialRevokedAt = now;
        this.credentialHash = null;
        this.branchId = null;
        this.status = StoreNodeStatus.DISABLED;
    }

    /**
     * Sets the branch this store serves, or clears it when {@code branchId} is null. The caller checks that the
     * branch exists and belongs to no other store.
     *
     * @throws BusinessRuleException STORE_REVOKED when the store was revoked: a revoked store has no branch
     */
    public void assignBranch(Long branchId) {
        if (isRevoked()) {
            throw new BusinessRuleException("STORE_REVOKED",
                    "The store was revoked and cannot be changed or activated again");
        }
        this.branchId = branchId;
    }

    /** True when a request carrying this store's token may be accepted. */
    public boolean canAuthenticate() {
        return status == StoreNodeStatus.ACTIVE && credentialHash != null && !isRevoked();
    }

    public boolean isRevoked() {
        return credentialRevokedAt != null;
    }

    /** A store is connected when its last heartbeat is recent. Used for the sync panel. */
    public boolean isConnected(Instant now) {
        return lastHeartbeatAt != null && !lastHeartbeatAt.isBefore(now.minus(CONNECTED_WINDOW));
    }

    /** Versions the store still has to download: the central node's latest minus the last one it confirmed. */
    public long pendingChanges(long latestVersion) {
        long downloaded = lastDownloadVersion == null ? 0L : lastDownloadVersion;
        return Math.max(0L, latestVersion - downloaded);
    }

    /** The store confirmed it applied changes up to {@code version}. The version only goes up. */
    public void acknowledgeDownload(long version) {
        if (lastDownloadVersion == null || version > lastDownloadVersion) {
            this.lastDownloadVersion = version;
        }
    }

    /** Records a heartbeat: the store's applied version, app version, and what it still has to upload. */
    public void recordHeartbeat(Instant now, long appliedVersion, String appVersion, int pendingUploadCount,
                                Instant oldestPendingAt) {
        this.lastHeartbeatAt = now;
        this.appVersion = appVersion == null ? null : appVersion.substring(0, Math.min(appVersion.length(), 20));
        this.pendingUploadCount = Math.max(0, pendingUploadCount);
        this.oldestPendingAt = oldestPendingAt;
        acknowledgeDownload(appliedVersion);
    }

    public String getCredentialHash() {
        return credentialHash;
    }

    public int getNodeNumber() {
        return nodeNumber;
    }

    public Long getBranchId() {
        return branchId;
    }

    public long getIdRangeStart() {
        return idRangeStart;
    }

    public long getIdRangeEnd() {
        return idRangeEnd;
    }

    public StoreNodeStatus getStatus() {
        return status;
    }

    public Instant getActivatedAt() {
        return activatedAt;
    }

    public Instant getCredentialRevokedAt() {
        return credentialRevokedAt;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public Long getLastDownloadVersion() {
        return lastDownloadVersion;
    }

    public Instant getLastUploadAt() {
        return lastUploadAt;
    }

    public String getAppVersion() {
        return appVersion;
    }

    public int getPendingUploadCount() {
        return pendingUploadCount;
    }

    public Instant getOldestPendingAt() {
        return oldestPendingAt;
    }
}
