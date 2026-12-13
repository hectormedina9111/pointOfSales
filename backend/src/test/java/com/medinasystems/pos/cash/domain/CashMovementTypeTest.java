package com.medinasystems.pos.cash.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-15 (cash count and register rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CashMovementTypeTest {

    @Test
    @DisplayName("Has exactly the deposit and withdrawal types, in that order")
    void hasDepositAndWithdrawal() {
        assertThat(CashMovementType.values()).containsExactly(CashMovementType.DEPOSIT, CashMovementType.WITHDRAWAL);
    }

    @Test
    @DisplayName("Stores the type names as they are written in the database column")
    void storesNamesAsText() {
        assertThat(CashMovementType.DEPOSIT.name()).isEqualTo("DEPOSIT");
        assertThat(CashMovementType.WITHDRAWAL.name()).isEqualTo("WITHDRAWAL");
    }
}
