package com.medinasystems.pos.sync.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.shared.BusinessConflictException;

/**
 * Covers UT-17 (store and connection request lifecycle) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class StoreConnectionRequestTest {

    private static final String REQUEST_KEY_HASH = "a".repeat(64);
    private static final String VERIFICATION_CODE = "ABC234";
    private static final long DECIDER = 7L;
    private static final long STORE_NODE_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-12T16:00:00Z");

    private static StoreConnectionRequest newRequest() {
        return new StoreConnectionRequest(REQUEST_KEY_HASH, 2, "  store-two  ", "192.168.56.11", "1.4.0",
                VERIFICATION_CODE);
    }

    @Test
    @DisplayName("A new request is PENDING, waits for the administrator and does not replace an active node")
    void newRequestIsPending() {
        StoreConnectionRequest request = newRequest();

        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.PENDING);
        assertThat(request.isPending()).isTrue();
        assertThat(request.isReplacesActiveNode()).isFalse();
        assertThat(request.getDecidedBy()).isNull();
        assertThat(request.getDecidedAt()).isNull();
        assertThat(request.getStoreNodeId()).isNull();
        assertThat(request.getRejectReason()).isNull();
        assertThat(request.getCollectedAt()).isNull();
    }

    @Test
    @DisplayName("A new request keeps the key hash, store number, verification code and app version")
    void newRequestKeepsSubmittedData() {
        StoreConnectionRequest request = newRequest();

        assertThat(request.getRequestKeyHash()).isEqualTo(REQUEST_KEY_HASH);
        assertThat(request.getNodeNumber()).isEqualTo(2);
        assertThat(request.getVerificationCode()).isEqualTo(VERIFICATION_CODE);
        assertThat(request.getIpAddress()).isEqualTo("192.168.56.11");
        assertThat(request.getAppVersion()).isEqualTo("1.4.0");
    }

    @Test
    @DisplayName("Strips the spaces around the hostname before keeping it")
    void hostnameIsStripped() {
        StoreConnectionRequest request = newRequest();

        assertThat(request.getHostname()).isEqualTo("store-two");
    }

    @Test
    @DisplayName("Cuts the hostname to 120 characters after stripping")
    void hostnameIsCutTo120Characters() {
        StoreConnectionRequest request = new StoreConnectionRequest(REQUEST_KEY_HASH, 2,
                "  " + "h".repeat(130) + "  ", null, null, VERIFICATION_CODE);

        assertThat(request.getHostname()).isEqualTo("h".repeat(120));
    }

    @Test
    @DisplayName("Cuts the IP address to 64 characters and the app version to 40")
    void ipAddressAndAppVersionAreCut() {
        StoreConnectionRequest request = new StoreConnectionRequest(REQUEST_KEY_HASH, 2, null,
                "i".repeat(70), "v".repeat(50), VERIFICATION_CODE);

        assertThat(request.getIpAddress()).isEqualTo("i".repeat(64));
        assertThat(request.getAppVersion()).isEqualTo("v".repeat(40));
    }

    @Test
    @DisplayName("Keeps missing optional data as null")
    void missingOptionalDataStaysNull() {
        StoreConnectionRequest request = new StoreConnectionRequest(REQUEST_KEY_HASH, 2, null, null, null,
                VERIFICATION_CODE);

        assertThat(request.getHostname()).isNull();
        assertThat(request.getIpAddress()).isNull();
        assertThat(request.getAppVersion()).isNull();
    }

    @Test
    @DisplayName("Approving a pending request records the administrator, the store node and the replacement flag")
    void approveRecordsDecision() {
        StoreConnectionRequest request = newRequest();

        request.approve(DECIDER, STORE_NODE_ID, true, NOW);

        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.APPROVED);
        assertThat(request.isPending()).isFalse();
        assertThat(request.getDecidedBy()).isEqualTo(DECIDER);
        assertThat(request.getDecidedAt()).isEqualTo(NOW);
        assertThat(request.getStoreNodeId()).isEqualTo(STORE_NODE_ID);
        assertThat(request.isReplacesActiveNode()).isTrue();
    }

    @Test
    @DisplayName("Rejecting a pending request records the administrator, the time and the reason without spaces")
    void rejectRecordsDecisionAndReason() {
        StoreConnectionRequest request = newRequest();

        request.reject(DECIDER, "  Wrong branch  ", NOW);

        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.REJECTED);
        assertThat(request.getDecidedBy()).isEqualTo(DECIDER);
        assertThat(request.getDecidedAt()).isEqualTo(NOW);
        assertThat(request.getRejectReason()).isEqualTo("Wrong branch");
        assertThat(request.getStoreNodeId()).isNull();
    }

    @Test
    @DisplayName("Cuts the rejection reason to 300 characters")
    void rejectCutsReasonTo300Characters() {
        StoreConnectionRequest request = newRequest();

        request.reject(DECIDER, "r".repeat(310), NOW);

        assertThat(request.getRejectReason()).isEqualTo("r".repeat(300));
    }

    @Test
    @DisplayName("Expiring a pending request (superseded by a newer one) rejects it without a decider")
    void expirePendingRequest() {
        StoreConnectionRequest request = newRequest();

        request.expire("Replaced by a newer request", NOW);

        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.REJECTED);
        assertThat(request.getDecidedAt()).isEqualTo(NOW);
        assertThat(request.getRejectReason()).isEqualTo("Replaced by a newer request");
        assertThat(request.getDecidedBy()).isNull();
        assertThat(request.getStoreNodeId()).isNull();
    }

    @Test
    @DisplayName("Expiring an approved request (store revoked before collecting) keeps who approved it and the node")
    void expireApprovedRequestKeepsApprover() {
        StoreConnectionRequest request = newRequest();
        request.approve(DECIDER, STORE_NODE_ID, false, NOW);

        request.expire("Store revoked before it collected", LATER);

        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.REJECTED);
        assertThat(request.getDecidedBy()).isEqualTo(DECIDER);
        assertThat(request.getStoreNodeId()).isEqualTo(STORE_NODE_ID);
        assertThat(request.getDecidedAt()).isEqualTo(LATER);
        assertThat(request.getRejectReason()).isEqualTo("Store revoked before it collected");
    }

    @Test
    @DisplayName("Collecting an approved request marks it COLLECTED with the time and keeps the approver")
    void collectMarksApprovedRequestCollected() {
        StoreConnectionRequest request = newRequest();
        request.approve(DECIDER, STORE_NODE_ID, false, NOW);

        request.collect(LATER);

        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.COLLECTED);
        assertThat(request.getCollectedAt()).isEqualTo(LATER);
        assertThat(request.getDecidedBy()).isEqualTo(DECIDER);
        assertThat(request.isPending()).isFalse();
    }

    @Test
    @DisplayName("Collecting the same request twice is rejected with a state error")
    void collectTwiceIsRejected() {
        StoreConnectionRequest request = newRequest();
        request.approve(DECIDER, STORE_NODE_ID, false, NOW);
        request.collect(LATER);

        assertThatThrownBy(() -> request.collect(LATER.plusSeconds(60)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(request.getCollectedAt()).isEqualTo(LATER);
    }

    @Test
    @DisplayName("Collecting a request that was not approved is rejected and leaves it unchanged")
    void collectPendingRequestIsRejected() {
        StoreConnectionRequest request = newRequest();

        assertThatThrownBy(() -> request.collect(LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.PENDING);
        assertThat(request.getCollectedAt()).isNull();
    }

    @Test
    @DisplayName("Approving a request that is no longer pending fails with CONNECTION_REQUEST_NOT_PENDING")
    void approveAfterDecisionIsRejected() {
        StoreConnectionRequest request = newRequest();
        request.reject(DECIDER, "Duplicate", NOW);

        assertThatThrownBy(() -> request.approve(DECIDER, STORE_NODE_ID, false, LATER))
                .isInstanceOfSatisfying(BusinessConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CONNECTION_REQUEST_NOT_PENDING"));
        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.REJECTED);
    }

    @Test
    @DisplayName("Rejecting a request that is no longer pending fails with CONNECTION_REQUEST_NOT_PENDING")
    void rejectAfterApprovalIsRejected() {
        StoreConnectionRequest request = newRequest();
        request.approve(DECIDER, STORE_NODE_ID, false, NOW);

        assertThatThrownBy(() -> request.reject(DECIDER, "Too late", LATER))
                .isInstanceOfSatisfying(BusinessConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CONNECTION_REQUEST_NOT_PENDING"));
        assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.APPROVED);
        assertThat(request.getRejectReason()).isNull();
    }

    @Test
    @DisplayName("Keeps the verification code exactly as the store sent it, for the administrator to compare")
    void verificationCodeIsKept() {
        StoreConnectionRequest request = newRequest();

        assertThat(request.getVerificationCode()).isEqualTo("ABC234");
    }
}
