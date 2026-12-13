package com.medinasystems.pos.sync.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.medinasystems.pos.shared.BusinessConflictException;

/**
 * Covers UT-17 (store and connection request lifecycle) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class ConnectionRequestStatusTest {

    private static final long DECIDER = 7L;
    private static final long STORE_NODE_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant LATER = Instant.parse("2026-12-12T16:00:00Z");
    private static final String NOT_PENDING = "CONNECTION_REQUEST_NOT_PENDING";

    /** A request that is in the given status, reached through the real transitions. */
    private static StoreConnectionRequest requestIn(ConnectionRequestStatus status) {
        StoreConnectionRequest request = new StoreConnectionRequest("a".repeat(64), 2, null, null, null, "ABC234");
        switch (status) {
            case PENDING -> {
                // Nothing to do: a new request is pending.
            }
            case APPROVED -> request.approve(DECIDER, STORE_NODE_ID, false, NOW);
            case REJECTED -> request.reject(DECIDER, "Duplicate", NOW);
            case COLLECTED -> {
                request.approve(DECIDER, STORE_NODE_ID, false, NOW);
                request.collect(LATER);
            }
        }
        return request;
    }

    @ParameterizedTest(name = "isPending is {1} for {0}")
    @CsvSource({"PENDING, true", "APPROVED, false", "REJECTED, false", "COLLECTED, false"})
    @DisplayName("Only a request in the PENDING status is pending")
    void onlyPendingStatusIsPending(ConnectionRequestStatus status, boolean expected) {
        assertThat(requestIn(status).isPending()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "approve from {0} allowed: {1}")
    @CsvSource({"PENDING, true", "APPROVED, false", "REJECTED, false", "COLLECTED, false"})
    @DisplayName("Approving is allowed only from PENDING")
    void approveOnlyFromPending(ConnectionRequestStatus from, boolean allowed) {
        StoreConnectionRequest request = requestIn(from);

        if (allowed) {
            request.approve(DECIDER, STORE_NODE_ID, false, LATER);
            assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.APPROVED);
        } else {
            assertThatThrownBy(() -> request.approve(DECIDER, STORE_NODE_ID, false, LATER))
                    .isInstanceOfSatisfying(BusinessConflictException.class,
                            e -> assertThat(e.getCode()).isEqualTo(NOT_PENDING));
            assertThat(request.getStatus()).isEqualTo(from);
        }
    }

    @ParameterizedTest(name = "reject from {0} allowed: {1}")
    @CsvSource({"PENDING, true", "APPROVED, false", "REJECTED, false", "COLLECTED, false"})
    @DisplayName("Rejecting is allowed only from PENDING")
    void rejectOnlyFromPending(ConnectionRequestStatus from, boolean allowed) {
        StoreConnectionRequest request = requestIn(from);

        if (allowed) {
            request.reject(DECIDER, "Wrong branch", LATER);
            assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.REJECTED);
        } else {
            assertThatThrownBy(() -> request.reject(DECIDER, "Wrong branch", LATER))
                    .isInstanceOfSatisfying(BusinessConflictException.class,
                            e -> assertThat(e.getCode()).isEqualTo(NOT_PENDING));
            assertThat(request.getStatus()).isEqualTo(from);
        }
    }

    @ParameterizedTest(name = "expire from {0} allowed: {1}")
    @CsvSource({"PENDING, true", "APPROVED, true", "REJECTED, false", "COLLECTED, false"})
    @DisplayName("Expiring is allowed from PENDING and APPROVED, never from a final status")
    void expireOnlyFromOpenStatuses(ConnectionRequestStatus from, boolean allowed) {
        StoreConnectionRequest request = requestIn(from);

        if (allowed) {
            request.expire("Expired", LATER);
            assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.REJECTED);
        } else {
            assertThatThrownBy(() -> request.expire("Expired", LATER))
                    .isInstanceOfSatisfying(BusinessConflictException.class,
                            e -> assertThat(e.getCode()).isEqualTo(NOT_PENDING));
            assertThat(request.getStatus()).isEqualTo(from);
        }
    }

    @ParameterizedTest(name = "collect from {0} allowed: {1}")
    @CsvSource({"PENDING, false", "APPROVED, true", "REJECTED, false", "COLLECTED, false"})
    @DisplayName("Collecting is allowed only from APPROVED, once")
    void collectOnlyFromApproved(ConnectionRequestStatus from, boolean allowed) {
        StoreConnectionRequest request = requestIn(from);

        if (allowed) {
            request.collect(LATER);
            assertThat(request.getStatus()).isEqualTo(ConnectionRequestStatus.COLLECTED);
        } else {
            assertThatThrownBy(() -> request.collect(LATER))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(request.getStatus()).isEqualTo(from);
        }
    }

}
