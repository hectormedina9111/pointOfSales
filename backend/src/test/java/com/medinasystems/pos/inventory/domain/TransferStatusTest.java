package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class TransferStatusTest {

    @Test
    @DisplayName("Transfer statuses are IN_TRANSIT, RECEIVED and RECEIVED_WITH_DIFFERENCES, in that order")
    void transferStatusValues() {
        assertThat(TransferStatus.values()).containsExactly(TransferStatus.IN_TRANSIT, TransferStatus.RECEIVED,
                TransferStatus.RECEIVED_WITH_DIFFERENCES);
    }
}
