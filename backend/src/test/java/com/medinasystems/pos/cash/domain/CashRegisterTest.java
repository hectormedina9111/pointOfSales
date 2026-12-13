package com.medinasystems.pos.cash.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-15 (cash count and register rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CashRegisterTest {

    private static final long BRANCH_ID = 2L;
    private static final long OTHER_BRANCH_ID = 4L;
    private static final String CODE = "CAJ1";
    private static final String NAME = "Register 1";
    private static final String RECEIPT_PREFIX = "001-001-01-";

    @Test
    @DisplayName("A new register stores its fields and is active when created as active")
    void createsActiveRegister() {
        CashRegister register = new CashRegister(BRANCH_ID, CODE, NAME, RECEIPT_PREFIX, true);

        assertThat(register.getBranchId()).isEqualTo(BRANCH_ID);
        assertThat(register.getCode()).isEqualTo(CODE);
        assertThat(register.getName()).isEqualTo(NAME);
        assertThat(register.getReceiptPrefix()).isEqualTo(RECEIPT_PREFIX);
        assertThat(register.isActive()).isTrue();
    }

    @Test
    @DisplayName("A register created as inactive reports itself as inactive")
    void createsInactiveRegister() {
        CashRegister register = new CashRegister(BRANCH_ID, CODE, NAME, RECEIPT_PREFIX, false);

        assertThat(register.isActive()).isFalse();
    }

    @Test
    @DisplayName("Rejects a register without a branch")
    void rejectsNullBranch() {
        assertThatThrownBy(() -> new CashRegister(null, CODE, NAME, RECEIPT_PREFIX, true))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("branchId is required");
    }

    @Test
    @DisplayName("Rejects a register without a code")
    void rejectsNullCode() {
        assertThatThrownBy(() -> new CashRegister(BRANCH_ID, null, NAME, RECEIPT_PREFIX, true))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("code is required");
    }

    @Test
    @DisplayName("Rejects a register without a name")
    void rejectsNullName() {
        assertThatThrownBy(() -> new CashRegister(BRANCH_ID, CODE, null, RECEIPT_PREFIX, true))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("name is required");
    }

    @Test
    @DisplayName("Rejects a register without a receipt prefix")
    void rejectsNullReceiptPrefix() {
        assertThatThrownBy(() -> new CashRegister(BRANCH_ID, CODE, NAME, null, true))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("receipt prefix is required");
    }

    @Test
    @DisplayName("Update replaces every field, including deactivating the register")
    void updateReplacesAllFields() {
        CashRegister register = new CashRegister(BRANCH_ID, CODE, NAME, RECEIPT_PREFIX, true);

        register.update(OTHER_BRANCH_ID, "CAJ2", "Register 2", "001-001-02-", false);

        assertThat(register.getBranchId()).isEqualTo(OTHER_BRANCH_ID);
        assertThat(register.getCode()).isEqualTo("CAJ2");
        assertThat(register.getName()).isEqualTo("Register 2");
        assertThat(register.getReceiptPrefix()).isEqualTo("001-001-02-");
        assertThat(register.isActive()).isFalse();
    }

    @Test
    @DisplayName("A failed update with a missing field keeps the previous values")
    void failedUpdateKeepsPreviousValues() {
        CashRegister register = new CashRegister(BRANCH_ID, CODE, NAME, RECEIPT_PREFIX, true);

        assertThatThrownBy(() -> register.update(OTHER_BRANCH_ID, null, "Register 2", "001-001-02-", false))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("code is required");
        assertThat(register.getBranchId()).isEqualTo(BRANCH_ID);
        assertThat(register.getCode()).isEqualTo(CODE);
        assertThat(register.getName()).isEqualTo(NAME);
        assertThat(register.isActive()).isTrue();
    }
}
