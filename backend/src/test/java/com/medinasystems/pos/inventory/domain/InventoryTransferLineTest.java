package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class InventoryTransferLineTest {

    private static final long PRODUCT_ID = 100L;

    @Test
    @DisplayName("A new line has no received quantity and no serial numbers")
    void newLineHasNoReceivedQuantityAndNoSerials() {
        InventoryTransferLine line = newLine();

        assertThat(line.getReceivedQuantity()).isNull();
        assertThat(line.getSerials()).isEmpty();
    }

    @Test
    @DisplayName("Records the received quantity, and a later record replaces the earlier one")
    void recordReceivedStoresAndReplacesQuantity() {
        InventoryTransferLine line = newLine();

        line.recordReceived(new BigDecimal("2.000"));
        assertThat(line.getReceivedQuantity()).isEqualTo(new BigDecimal("2.000"));

        line.recordReceived(new BigDecimal("1.500"));
        assertThat(line.getReceivedQuantity()).isEqualTo(new BigDecimal("1.500"));
        assertThat(line.getQuantity()).isEqualTo(new BigDecimal("2.000"));
    }

    @Test
    @DisplayName("Records zero received when nothing of the line arrived")
    void recordReceivedZeroWhenNothingArrived() {
        InventoryTransferLine line = newLine();

        line.recordReceived(BigDecimal.ZERO);

        assertThat(line.getReceivedQuantity()).isEqualTo(BigDecimal.ZERO);
    }

    @Test
    @DisplayName("Keeps the serial numbers of the line in the order they were added")
    void serialsKeepInsertionOrder() {
        InventoryTransferLine line = newLine();

        InventoryTransferSerial first = line.addSerial("SN-1", null, null);
        InventoryTransferSerial second = line.addSerial("SN-2", null, null);

        assertThat(line.getSerials()).containsExactly(first, second);
    }

    private static InventoryTransferLine newLine() {
        InventoryTransfer transfer = new InventoryTransfer("TRF-000001", 1L, 2L, null, "send-key-1",
                Instant.parse("2026-12-12T15:00:00Z"), 10L);
        return transfer.addLine(PRODUCT_ID, new BigDecimal("2.000"), new BigDecimal("10.0000"));
    }
}
