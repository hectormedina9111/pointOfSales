package com.medinasystems.pos.sync.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-17 (store and connection request lifecycle) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class StoreConnectionAttemptTest {

    private static final String REQUEST_KEY = "request-key-1234";
    private static final String VERIFICATION_CODE = "ABC234";
    private static final long REQUEST_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-12T16:00:00Z");

    private static StoreConnectionAttempt newAttempt() {
        return new StoreConnectionAttempt(REQUEST_KEY, VERIFICATION_CODE);
    }

    @Test
    @DisplayName("A new attempt is NOT_SENT, keeps its secret and code, and has no request yet")
    void newAttemptIsNotSent() {
        StoreConnectionAttempt attempt = newAttempt();

        assertThat(attempt.getStatus()).isEqualTo(StoreConnectionAttempt.Status.NOT_SENT);
        assertThat(attempt.getRequestKey()).isEqualTo(REQUEST_KEY);
        assertThat(attempt.getVerificationCode()).isEqualTo(VERIFICATION_CODE);
        assertThat(attempt.getRequestId()).isNull();
        assertThat(attempt.getSentAt()).isNull();
        assertThat(attempt.getLastCheckedAt()).isNull();
        assertThat(attempt.getLastError()).isNull();
        assertThat(attempt.getRejectReason()).isNull();
    }

    @Test
    @DisplayName("Marking the attempt as sent records the central request id and starts the checks")
    void markSentRecordsRequest() {
        StoreConnectionAttempt attempt = newAttempt();

        attempt.markSent(REQUEST_ID, NOW);

        assertThat(attempt.getStatus()).isEqualTo(StoreConnectionAttempt.Status.PENDING);
        assertThat(attempt.getRequestId()).isEqualTo(REQUEST_ID);
        assertThat(attempt.getSentAt()).isEqualTo(NOW);
        assertThat(attempt.getLastCheckedAt()).isEqualTo(NOW);
        assertThat(attempt.getRequestKey()).isEqualTo(REQUEST_KEY);
    }

    @Test
    @DisplayName("Marking the attempt as sent clears the last error of the earlier try")
    void markSentClearsPreviousError() {
        StoreConnectionAttempt attempt = newAttempt();
        attempt.markError("CENTRAL_UNREACHABLE", NOW);

        attempt.markSent(REQUEST_ID, LATER);

        assertThat(attempt.getLastError()).isNull();
    }

    @Test
    @DisplayName("A pending check updates the check time, clears the error and keeps the send time")
    void markCheckedUpdatesTimeAndClearsError() {
        StoreConnectionAttempt attempt = newAttempt();
        attempt.markSent(REQUEST_ID, NOW);
        attempt.markError("TIMEOUT", LATER);

        attempt.markChecked(LATER.plusSeconds(30));

        assertThat(attempt.getStatus()).isEqualTo(StoreConnectionAttempt.Status.PENDING);
        assertThat(attempt.getLastCheckedAt()).isEqualTo(LATER.plusSeconds(30));
        assertThat(attempt.getLastError()).isNull();
        assertThat(attempt.getSentAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("A failed check keeps the PENDING status and records the error code and the time")
    void markErrorKeepsStatusAndRecordsCode() {
        StoreConnectionAttempt attempt = newAttempt();
        attempt.markSent(REQUEST_ID, NOW);

        attempt.markError("CENTRAL_UNREACHABLE", LATER);

        assertThat(attempt.getStatus()).isEqualTo(StoreConnectionAttempt.Status.PENDING);
        assertThat(attempt.getRequestId()).isEqualTo(REQUEST_ID);
        assertThat(attempt.getLastCheckedAt()).isEqualTo(LATER);
        assertThat(attempt.getLastError()).isEqualTo("CENTRAL_UNREACHABLE");
    }

    @Test
    @DisplayName("Cuts the recorded error code to 300 characters")
    void markErrorCutsCodeTo300Characters() {
        StoreConnectionAttempt attempt = newAttempt();

        attempt.markError("e".repeat(320), NOW);

        assertThat(attempt.getLastError()).isEqualTo("e".repeat(300));
    }

    @Test
    @DisplayName("A rejection stores the reason, marks the attempt REJECTED and clears the error")
    void markRejectedStoresReason() {
        StoreConnectionAttempt attempt = newAttempt();
        attempt.markSent(REQUEST_ID, NOW);
        attempt.markError("TIMEOUT", NOW);

        attempt.markRejected("Store number already in use", LATER);

        assertThat(attempt.getStatus()).isEqualTo(StoreConnectionAttempt.Status.REJECTED);
        assertThat(attempt.getRejectReason()).isEqualTo("Store number already in use");
        assertThat(attempt.getLastCheckedAt()).isEqualTo(LATER);
        assertThat(attempt.getLastError()).isNull();
    }

    @Test
    @DisplayName("Cuts the rejection reason to 300 characters")
    void markRejectedCutsReasonTo300Characters() {
        StoreConnectionAttempt attempt = newAttempt();

        attempt.markRejected("r".repeat(320), NOW);

        assertThat(attempt.getRejectReason()).isEqualTo("r".repeat(300));
    }

    @Test
    @DisplayName("A rejection without a reason keeps the reason empty")
    void markRejectedWithoutReasonKeepsNull() {
        StoreConnectionAttempt attempt = newAttempt();

        attempt.markRejected(null, NOW);

        assertThat(attempt.getStatus()).isEqualTo(StoreConnectionAttempt.Status.REJECTED);
        assertThat(attempt.getRejectReason()).isNull();
    }

    @Test
    @DisplayName("When the central node forgets the request, the attempt goes back to NOT_SENT with the same secret")
    void markNotSentResetsRequestButKeepsSecret() {
        StoreConnectionAttempt attempt = newAttempt();
        attempt.markSent(REQUEST_ID, NOW);

        attempt.markNotSent("REQUEST_NOT_FOUND", LATER);

        assertThat(attempt.getStatus()).isEqualTo(StoreConnectionAttempt.Status.NOT_SENT);
        assertThat(attempt.getRequestId()).isNull();
        assertThat(attempt.getSentAt()).isNull();
        assertThat(attempt.getLastCheckedAt()).isEqualTo(LATER);
        assertThat(attempt.getLastError()).isEqualTo("REQUEST_NOT_FOUND");
        assertThat(attempt.getRequestKey()).isEqualTo(REQUEST_KEY);
        assertThat(attempt.getVerificationCode()).isEqualTo(VERIFICATION_CODE);
    }
}
