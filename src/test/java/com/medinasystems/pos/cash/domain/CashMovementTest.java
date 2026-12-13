package com.medinasystems.pos.cash.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-15 (cash count and register rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CashMovementTest {

    private static final long SESSION_ID = 1L;
    private static final long CASHIER_ID = 7L;
    private static final long AUTHORIZER_ID = 9L;
    private static final BigDecimal AMOUNT = new BigDecimal("15.50");
    private static final String REASON = "Bank drop";
    private static final Instant MOVED_AT = Instant.parse("2026-12-12T15:00:00Z");

    @Test
    @DisplayName("Keeps the session, type, amount, reason, time, cashier and authorizer as given")
    void keepsAllFields() {
        CashMovement movement = new CashMovement(SESSION_ID, CashMovementType.WITHDRAWAL, AMOUNT, REASON, MOVED_AT,
                CASHIER_ID, AUTHORIZER_ID);

        assertThat(movement.getCashSessionId()).isEqualTo(SESSION_ID);
        assertThat(movement.getType()).isEqualTo(CashMovementType.WITHDRAWAL);
        assertThat(movement.getAmount()).isEqualTo(new BigDecimal("15.50"));
        assertThat(movement.getReason()).isEqualTo(REASON);
        assertThat(movement.getMovedAt()).isEqualTo(MOVED_AT);
        assertThat(movement.getUserId()).isEqualTo(CASHIER_ID);
        assertThat(movement.getAuthorizedBy()).isEqualTo(AUTHORIZER_ID);
    }

    @Test
    @DisplayName("A movement without an authorizer keeps the authorizer empty")
    void authorizerMayBeEmpty() {
        CashMovement movement = new CashMovement(SESSION_ID, CashMovementType.DEPOSIT, AMOUNT, REASON, MOVED_AT,
                CASHIER_ID, null);

        assertThat(movement.getAuthorizedBy()).isNull();
    }

    @Test
    @DisplayName("Rejects a movement without a session")
    void rejectsNullSession() {
        assertThatThrownBy(() -> new CashMovement(null, CashMovementType.DEPOSIT, AMOUNT, REASON, MOVED_AT,
                CASHIER_ID, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("cashSessionId is required");
    }

    @Test
    @DisplayName("Rejects a movement without a type")
    void rejectsNullType() {
        assertThatThrownBy(() -> new CashMovement(SESSION_ID, null, AMOUNT, REASON, MOVED_AT, CASHIER_ID, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("type is required");
    }

    @Test
    @DisplayName("Rejects a movement without an amount")
    void rejectsNullAmount() {
        assertThatThrownBy(() -> new CashMovement(SESSION_ID, CashMovementType.DEPOSIT, null, REASON, MOVED_AT,
                CASHIER_ID, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("amount is required");
    }

    @Test
    @DisplayName("Rejects a movement without a reason")
    void rejectsNullReason() {
        assertThatThrownBy(() -> new CashMovement(SESSION_ID, CashMovementType.DEPOSIT, AMOUNT, null, MOVED_AT,
                CASHIER_ID, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("reason is required");
    }

    @Test
    @DisplayName("Rejects a movement without a time")
    void rejectsNullMovementTime() {
        assertThatThrownBy(() -> new CashMovement(SESSION_ID, CashMovementType.DEPOSIT, AMOUNT, REASON, null,
                CASHIER_ID, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("movedAt is required");
    }
}
