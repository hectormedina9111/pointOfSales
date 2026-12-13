package com.medinasystems.pos.sync.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-17 (store and connection request lifecycle) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class StoreNodeTest {

    private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-12T16:00:00Z");
    private static final Instant OLDEST_PENDING = Instant.parse("2026-12-12T14:30:00Z");
    private static final long BRANCH_ID = 10L;

    private static StoreNode activeStore() {
        StoreNode node = new StoreNode(1, BRANCH_ID);
        node.issueCredential(NOW);
        return node;
    }

    @Test
    @DisplayName("A new store has no credential, so it cannot authenticate yet")
    void newStoreCannotAuthenticate() {
        StoreNode node = new StoreNode(1, BRANCH_ID);

        assertThat(node.getCredentialHash()).isNull();
        assertThat(node.getActivatedAt()).isNull();
        assertThat(node.canAuthenticate()).isFalse();
        assertThat(node.isRevoked()).isFalse();
    }

    @Test
    @DisplayName("Issuing the credential activates the store and returns the token in clear")
    void issuingCredentialActivatesStore() {
        StoreNode node = new StoreNode(1, BRANCH_ID);

        String token = node.issueCredential(NOW);

        assertThat(token).isNotBlank();
        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.ACTIVE);
        assertThat(node.getActivatedAt()).isEqualTo(NOW);
        assertThat(node.canAuthenticate()).isTrue();
    }

    @Test
    @DisplayName("Keeps only the SHA-256 hash of the issued token, never the token itself")
    void storesOnlyHashOfToken() {
        StoreNode node = new StoreNode(1, BRANCH_ID);

        String token = node.issueCredential(NOW);

        assertThat(node.getCredentialHash())
                .isEqualTo(StoreTokens.sha256Hex(token))
                .isNotEqualTo(token)
                .hasSize(64);
    }

    @Test
    @DisplayName("The stored hash matches the issued token and does not match any other value")
    void hashVerifiesOnlyTheIssuedToken() {
        StoreNode node = new StoreNode(1, BRANCH_ID);
        String token = node.issueCredential(NOW);

        assertThat(StoreTokens.sha256Hex(token)).isEqualTo(node.getCredentialHash());
        assertThat(StoreTokens.sha256Hex(token + "x")).isNotEqualTo(node.getCredentialHash());
        assertThat(StoreTokens.sha256Hex("another-token")).isNotEqualTo(node.getCredentialHash());
    }

    @Test
    @DisplayName("Issuing a credential again replaces the previous token, so the old installation stops working")
    void reissuingCredentialReplacesPreviousToken() {
        StoreNode node = new StoreNode(1, BRANCH_ID);
        String first = node.issueCredential(NOW);

        String second = node.issueCredential(LATER);

        assertThat(second).isNotEqualTo(first);
        assertThat(node.getCredentialHash())
                .isEqualTo(StoreTokens.sha256Hex(second))
                .isNotEqualTo(StoreTokens.sha256Hex(first));
        assertThat(node.getActivatedAt()).isEqualTo(LATER);
    }

    @Test
    @DisplayName("Rejects issuing a credential to a revoked store with STORE_REVOKED and keeps it disabled")
    void issuingCredentialToRevokedStoreIsRejected() {
        StoreNode node = activeStore();
        node.revoke(NOW);

        assertThatThrownBy(() -> node.issueCredential(LATER))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("STORE_REVOKED"));
        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.DISABLED);
        assertThat(node.getCredentialHash()).isNull();
    }

    @Test
    @DisplayName("Suspending the credential for a replacement stops authentication and returns the store to PENDING")
    void suspendingCredentialStopsAuthentication() {
        StoreNode node = activeStore();

        node.suspendCredential();

        assertThat(node.getCredentialHash()).isNull();
        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.PENDING);
        assertThat(node.canAuthenticate()).isFalse();
        assertThat(node.isRevoked()).isFalse();
    }

    @Test
    @DisplayName("A store whose credential was suspended can collect a new one and become ACTIVE again")
    void suspendedStoreCollectsNewCredential() {
        StoreNode node = activeStore();
        node.suspendCredential();

        String token = node.issueCredential(LATER);

        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.ACTIVE);
        assertThat(node.getCredentialHash()).isEqualTo(StoreTokens.sha256Hex(token));
        assertThat(node.canAuthenticate()).isTrue();
    }

    @Test
    @DisplayName("Revoking an active store disables it, drops its credential and releases its branch")
    void revokingReleasesBranchAndCredential() {
        StoreNode node = activeStore();
        assertThat(node.getBranchId()).isEqualTo(BRANCH_ID);

        node.revoke(NOW);

        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.DISABLED);
        assertThat(node.isRevoked()).isTrue();
        assertThat(node.getCredentialRevokedAt()).isEqualTo(NOW);
        assertThat(node.getCredentialHash()).isNull();
        assertThat(node.getBranchId()).isNull();
        assertThat(node.canAuthenticate()).isFalse();
    }

    @Test
    @DisplayName("Revoking a store twice keeps the time of the first revocation")
    void revokingTwiceKeepsFirstRevocationTime() {
        StoreNode node = activeStore();
        node.revoke(NOW);

        node.revoke(LATER);

        assertThat(node.getCredentialRevokedAt()).isEqualTo(NOW);
        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.DISABLED);
    }

    @Test
    @DisplayName("Revoking a store that never activated disables it without a credential to drop")
    void revokingPendingStoreDisablesIt() {
        StoreNode node = new StoreNode(3, BRANCH_ID);

        node.revoke(NOW);

        assertThat(node.isRevoked()).isTrue();
        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.DISABLED);
        assertThat(node.getBranchId()).isNull();
    }

    @Test
    @DisplayName("Assigns and clears the branch of a store that is not revoked")
    void assignsAndClearsBranch() {
        StoreNode node = new StoreNode(1, null);

        node.assignBranch(30L);
        assertThat(node.getBranchId()).isEqualTo(30L);

        node.assignBranch(null);
        assertThat(node.getBranchId()).isNull();
    }

    @Test
    @DisplayName("Rejects assigning a branch to a revoked store with STORE_REVOKED and keeps it without branch")
    void assigningBranchToRevokedStoreIsRejected() {
        StoreNode node = activeStore();
        node.revoke(NOW);

        assertThatThrownBy(() -> node.assignBranch(30L))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("STORE_REVOKED"));
        assertThat(node.getBranchId()).isNull();
    }

    @Test
    @DisplayName("A store is not connected before any heartbeat")
    void notConnectedBeforeFirstHeartbeat() {
        StoreNode node = activeStore();

        assertThat(node.isConnected(NOW)).isFalse();
    }

    @Test
    @DisplayName("A store is connected while its last heartbeat is within the connected window, boundary included")
    void connectedWithinWindowBoundaryIncluded() {
        StoreNode node = activeStore();
        node.recordHeartbeat(NOW, 0L, "1.0.0", 0, null);

        assertThat(node.isConnected(NOW)).isTrue();
        assertThat(node.isConnected(NOW.plus(StoreNode.CONNECTED_WINDOW))).isTrue();
        assertThat(node.isConnected(NOW.plus(StoreNode.CONNECTED_WINDOW).plusMillis(1))).isFalse();
    }

    @Test
    @DisplayName("The connected window is two minutes")
    void connectedWindowIsTwoMinutes() {
        assertThat(StoreNode.CONNECTED_WINDOW).hasSeconds(120);
    }

    @Test
    @DisplayName("Without any acknowledged download, every version of the central node is still pending")
    void pendingChangesWithoutDownloadsIsWholeLatest() {
        StoreNode node = activeStore();

        assertThat(node.pendingChanges(42L)).isEqualTo(42L);
    }

    @Test
    @DisplayName("Pending changes are the central versions minus the last one the store confirmed")
    void pendingChangesIsDifferenceToLastDownload() {
        StoreNode node = activeStore();
        node.acknowledgeDownload(30L);

        assertThat(node.pendingChanges(42L)).isEqualTo(12L);
    }

    @Test
    @DisplayName("Pending changes never go below zero when the store is ahead of the central node")
    void pendingChangesNeverNegative() {
        StoreNode node = activeStore();
        node.acknowledgeDownload(50L);

        assertThat(node.pendingChanges(42L)).isZero();
    }

    @Test
    @DisplayName("The confirmed download version only goes up")
    void acknowledgedDownloadOnlyMovesForward() {
        StoreNode node = activeStore();

        node.acknowledgeDownload(30L);
        node.acknowledgeDownload(20L);
        assertThat(node.getLastDownloadVersion()).isEqualTo(30L);

        node.acknowledgeDownload(35L);
        assertThat(node.getLastDownloadVersion()).isEqualTo(35L);
    }

    @Test
    @DisplayName("A heartbeat records the connection data and the pending upload counters")
    void heartbeatRecordsConnectionAndPendingUploads() {
        StoreNode node = activeStore();

        node.recordHeartbeat(NOW, 25L, "2.1.0", 3, OLDEST_PENDING);

        assertThat(node.getLastHeartbeatAt()).isEqualTo(NOW);
        assertThat(node.getAppVersion()).isEqualTo("2.1.0");
        assertThat(node.getPendingUploadCount()).isEqualTo(3);
        assertThat(node.getOldestPendingAt()).isEqualTo(OLDEST_PENDING);
        assertThat(node.getLastDownloadVersion()).isEqualTo(25L);
    }

    @Test
    @DisplayName("A heartbeat with a negative pending count stores zero")
    void heartbeatClampsNegativePendingCount() {
        StoreNode node = activeStore();

        node.recordHeartbeat(NOW, 0L, "2.1.0", -5, null);

        assertThat(node.getPendingUploadCount()).isZero();
    }

    @Test
    @DisplayName("A heartbeat cuts the app version to 20 characters")
    void heartbeatCutsAppVersionTo20Characters() {
        StoreNode node = activeStore();

        node.recordHeartbeat(NOW, 0L, "v".repeat(25), 0, null);

        assertThat(node.getAppVersion()).isEqualTo("v".repeat(20));
    }

    @Test
    @DisplayName("A heartbeat without app version clears the stored one")
    void heartbeatWithoutAppVersionClearsIt() {
        StoreNode node = activeStore();
        node.recordHeartbeat(NOW, 0L, "2.1.0", 0, null);

        node.recordHeartbeat(LATER, 0L, null, 0, null);

        assertThat(node.getAppVersion()).isNull();
    }

    @Test
    @DisplayName("A heartbeat reporting an older applied version does not lower the confirmed download version")
    void heartbeatDoesNotLowerDownloadVersion() {
        StoreNode node = activeStore();
        node.acknowledgeDownload(40L);

        node.recordHeartbeat(NOW, 30L, "2.1.0", 0, null);

        assertThat(node.getLastDownloadVersion()).isEqualTo(40L);
    }

    @Test
    @DisplayName("A new store has no heartbeat, no pending uploads and no oldest pending time")
    void newStoreHasNoPendingUploads() {
        StoreNode node = new StoreNode(1, BRANCH_ID);

        assertThat(node.getLastHeartbeatAt()).isNull();
        assertThat(node.getPendingUploadCount()).isZero();
        assertThat(node.getOldestPendingAt()).isNull();
        assertThat(node.getLastDownloadVersion()).isNull();
    }
}
