package com.medinasystems.pos.sync.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-17 (store and connection request lifecycle) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class StoreIdentityTest {

    private static final long STORE_NODE_ID = 1L;
    private static final int NODE_NUMBER = 1;
    private static final long BRANCH_ID = 10L;
    private static final long RANGE_START = 1_000_000_001L;
    private static final long RANGE_END = 1_999_999_999L;
    private static final String CENTRAL_URL = "http://192.168.56.10:8080";
    private static final String STORE_TOKEN = "store-token-value";
    private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-12T16:00:00Z");

    private static StoreIdentity newIdentity() {
        return new StoreIdentity(STORE_NODE_ID, NODE_NUMBER, BRANCH_ID, RANGE_START, RANGE_END, CENTRAL_URL,
                STORE_TOKEN, NOW);
    }

    @Test
    @DisplayName("Keeps the activation data it was created with, including the token in clear")
    void keepsActivationData() {
        StoreIdentity identity = newIdentity();

        assertThat(identity.getStoreNodeId()).isEqualTo(STORE_NODE_ID);
        assertThat(identity.getNodeNumber()).isEqualTo(NODE_NUMBER);
        assertThat(identity.getBranchId()).isEqualTo(BRANCH_ID);
        assertThat(identity.getIdRangeStart()).isEqualTo(RANGE_START);
        assertThat(identity.getIdRangeEnd()).isEqualTo(RANGE_END);
        assertThat(identity.getCentralUrl()).isEqualTo(CENTRAL_URL);
        assertThat(identity.getStoreToken()).isEqualTo(STORE_TOKEN);
        assertThat(identity.getActivatedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("A new identity has no snapshot, no applied version and no sync yet")
    void newIdentityHasNoSyncYet() {
        StoreIdentity identity = newIdentity();

        assertThat(identity.getLastAppliedVersion()).isZero();
        assertThat(identity.getSnapshotCompletedAt()).isNull();
        assertThat(identity.getLastSyncAt()).isNull();
        assertThat(identity.getLastSyncError()).isNull();
    }

    @Test
    @DisplayName("Rejects a range whose end is not above its start")
    void rejectsRangeEndNotAboveStart() {
        assertThatThrownBy(() -> new StoreIdentity(STORE_NODE_ID, NODE_NUMBER, BRANCH_ID, RANGE_START, RANGE_START,
                CENTRAL_URL, STORE_TOKEN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StoreIdentity(STORE_NODE_ID, NODE_NUMBER, BRANCH_ID, RANGE_START,
                RANGE_START - 1, CENTRAL_URL, STORE_TOKEN, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Accepts a range whose end is one above its start")
    void acceptsRangeEndOneAboveStart() {
        StoreIdentity identity = new StoreIdentity(STORE_NODE_ID, NODE_NUMBER, BRANCH_ID, RANGE_START,
                RANGE_START + 1, CENTRAL_URL, STORE_TOKEN, NOW);

        assertThat(identity.getIdRangeEnd()).isEqualTo(RANGE_START + 1);
    }

    @Test
    @DisplayName("Completing the snapshot records the applied version and the time")
    void completeSnapshotRecordsVersionAndTime() {
        StoreIdentity identity = newIdentity();

        identity.completeSnapshot(120L, NOW);

        assertThat(identity.getLastAppliedVersion()).isEqualTo(120L);
        assertThat(identity.getSnapshotCompletedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Requiring a snapshot clears the snapshot time but keeps the applied version")
    void requireSnapshotClearsSnapshotKeepsVersion() {
        StoreIdentity identity = newIdentity();
        identity.completeSnapshot(120L, NOW);

        identity.requireSnapshot();

        assertThat(identity.getSnapshotCompletedAt()).isNull();
        assertThat(identity.getLastAppliedVersion()).isEqualTo(120L);
    }

    @Test
    @DisplayName("Updating the branch reports whether it changed")
    void updateBranchReportsChange() {
        StoreIdentity identity = newIdentity();

        assertThat(identity.updateBranch(11L)).isTrue();
        assertThat(identity.getBranchId()).isEqualTo(11L);
        assertThat(identity.updateBranch(11L)).isFalse();

        assertThat(identity.updateBranch(null)).isTrue();
        assertThat(identity.getBranchId()).isNull();
        assertThat(identity.updateBranch(null)).isFalse();
    }

    @Test
    @DisplayName("The applied version moves forward only")
    void advanceAppliedVersionOnlyForward() {
        StoreIdentity identity = newIdentity();

        identity.advanceAppliedVersion(50L);
        assertThat(identity.getLastAppliedVersion()).isEqualTo(50L);

        identity.advanceAppliedVersion(40L);
        identity.advanceAppliedVersion(50L);
        assertThat(identity.getLastAppliedVersion()).isEqualTo(50L);

        identity.advanceAppliedVersion(60L);
        assertThat(identity.getLastAppliedVersion()).isEqualTo(60L);
    }

    @Test
    @DisplayName("A successful sync records its time and clears the last error")
    void recordSyncSuccessClearsError() {
        StoreIdentity identity = newIdentity();
        identity.recordSyncError(NOW, "Connection refused");

        identity.recordSyncSuccess(LATER);

        assertThat(identity.getLastSyncAt()).isEqualTo(LATER);
        assertThat(identity.getLastSyncError()).isNull();
    }

    @Test
    @DisplayName("A failed sync records its time and the message")
    void recordSyncErrorStoresMessage() {
        StoreIdentity identity = newIdentity();

        identity.recordSyncError(NOW, "Central unreachable");

        assertThat(identity.getLastSyncAt()).isEqualTo(NOW);
        assertThat(identity.getLastSyncError()).isEqualTo("Central unreachable");
    }

    @Test
    @DisplayName("Cuts a sync error message to 500 characters")
    void recordSyncErrorCutsMessageTo500() {
        StoreIdentity identity = newIdentity();

        identity.recordSyncError(NOW, "m".repeat(600));

        assertThat(identity.getLastSyncError()).isEqualTo("m".repeat(500));
    }

    @Test
    @DisplayName("A sync error without a message is recorded as Unknown error")
    void recordSyncErrorWithoutMessageUsesDefault() {
        StoreIdentity identity = newIdentity();

        identity.recordSyncError(NOW, null);

        assertThat(identity.getLastSyncError()).isEqualTo("Unknown error");
    }
}
