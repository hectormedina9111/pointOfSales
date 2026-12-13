package com.medinasystems.pos.cash.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-15 (cash count and register rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CashSessionStatusTest {

    @Test
    @DisplayName("Has exactly the open and closed statuses, in that order")
    void hasOpenAndClosed() {
        assertThat(CashSessionStatus.values()).containsExactly(CashSessionStatus.OPEN, CashSessionStatus.CLOSED);
    }

    @Test
    @DisplayName("Stores the status names as they are written in the database column")
    void storesNamesAsText() {
        assertThat(CashSessionStatus.OPEN.name()).isEqualTo("OPEN");
        assertThat(CashSessionStatus.CLOSED.name()).isEqualTo("CLOSED");
    }
}
