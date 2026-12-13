package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class TransferDirectionTest {

    @Test
    @DisplayName("Transfer directions are OUTGOING and INCOMING, in that order")
    void transferDirectionValues() {
        assertThat(TransferDirection.values()).containsExactly(TransferDirection.OUTGOING, TransferDirection.INCOMING);
    }
}
