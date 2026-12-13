package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class InventoryTransferTest {

    private static final String NUMBER = "TRF-000001";
    private static final long ORIGIN_BRANCH_ID = 1L;
    private static final long DESTINATION_BRANCH_ID = 2L;
    private static final long SENDER_ID = 10L;
    private static final long RECEIVER_ID = 20L;
    private static final Instant SENT_AT = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-13T09:30:00Z");

    @Test
    @DisplayName("A new transfer is IN_TRANSIT, keeps its branches, number, sender and send key, and has no lines")
    void newTransferIsInTransit() {
        InventoryTransfer transfer = newTransfer("send-key-1");

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.IN_TRANSIT);
        assertThat(transfer.getNumber()).isEqualTo(NUMBER);
        assertThat(transfer.getOriginBranchId()).isEqualTo(ORIGIN_BRANCH_ID);
        assertThat(transfer.getDestinationBranchId()).isEqualTo(DESTINATION_BRANCH_ID);
        assertThat(transfer.getSentAt()).isEqualTo(SENT_AT);
        assertThat(transfer.getSentBy()).isEqualTo(SENDER_ID);
        assertThat(transfer.getSendIdempotencyKey()).isEqualTo("send-key-1");
        assertThat(transfer.getLines()).isEmpty();
    }

    @Test
    @DisplayName("A sent transfer has no receipt data until the destination receives it")
    void receiptFieldsAreEmptyBeforeReceipt() {
        InventoryTransfer transfer = newTransfer("send-key-1");

        assertThat(transfer.getReceivedAt()).isNull();
        assertThat(transfer.getReceivedBy()).isNull();
        assertThat(transfer.getReceiveNotes()).isNull();
        assertThat(transfer.getReceiveIdempotencyKey()).isNull();
    }

    @Test
    @DisplayName("Adds lines in order, each with the sent quantity and cost and no received quantity")
    void addLineKeepsSentDataInOrder() {
        InventoryTransfer transfer = newTransfer("send-key-1");

        InventoryTransferLine first = transfer.addLine(100L, new BigDecimal("2.500"), new BigDecimal("10.0000"));
        InventoryTransferLine second = transfer.addLine(200L, new BigDecimal("4"), new BigDecimal("3.5000"));

        assertThat(transfer.getLines()).containsExactly(first, second);
        assertThat(first.getProductId()).isEqualTo(100L);
        assertThat(first.getQuantity()).isEqualTo(new BigDecimal("2.500"));
        assertThat(first.getUnitCost()).isEqualTo(new BigDecimal("10.0000"));
        assertThat(first.getReceivedQuantity()).isNull();
        assertThat(second.getProductId()).isEqualTo(200L);
        assertThat(second.getQuantity()).isEqualTo(new BigDecimal("4"));
    }

    @Test
    @DisplayName("Receiving every unit sets RECEIVED with who received it, when, the notes and the receipt key")
    void receiveAllUnitsMarksReceived() {
        InventoryTransfer transfer = newTransfer("send-key-1");

        transfer.receive(TransferStatus.RECEIVED, RECEIVED_AT, RECEIVER_ID, "all good", "receive-key-1");

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.RECEIVED);
        assertThat(transfer.getReceivedAt()).isEqualTo(RECEIVED_AT);
        assertThat(transfer.getReceivedBy()).isEqualTo(RECEIVER_ID);
        assertThat(transfer.getReceiveNotes()).isEqualTo("all good");
        assertThat(transfer.getReceiveIdempotencyKey()).isEqualTo("receive-key-1");
    }

    @Test
    @DisplayName("Receiving with a difference sets RECEIVED_WITH_DIFFERENCES")
    void receiveWithDifferencesMarksReceivedWithDifferences() {
        InventoryTransfer transfer = newTransfer("send-key-1");

        transfer.receive(TransferStatus.RECEIVED_WITH_DIFFERENCES, RECEIVED_AT, RECEIVER_ID, "one box broken",
                "receive-key-2");

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.RECEIVED_WITH_DIFFERENCES);
        assertThat(transfer.getReceiveNotes()).isEqualTo("one box broken");
        assertThat(transfer.getReceiveIdempotencyKey()).isEqualTo("receive-key-2");
    }

    @Test
    @DisplayName("Receiving keeps the send data and the sent lines unchanged, and records no received quantity")
    void receiveKeepsSendDataAndSentLines() {
        InventoryTransfer transfer = newTransfer("send-key-1");
        InventoryTransferLine line = transfer.addLine(100L, new BigDecimal("5.000"), new BigDecimal("8.0000"));

        transfer.receive(TransferStatus.RECEIVED, RECEIVED_AT, RECEIVER_ID, null, "receive-key-1");

        assertThat(transfer.getSentAt()).isEqualTo(SENT_AT);
        assertThat(transfer.getSentBy()).isEqualTo(SENDER_ID);
        assertThat(transfer.getSendIdempotencyKey()).isEqualTo("send-key-1");
        assertThat(transfer.getLines()).containsExactly(line);
        assertThat(line.getQuantity()).isEqualTo(new BigDecimal("5.000"));
        assertThat(line.getReceivedQuantity()).isNull();
    }

    private static InventoryTransfer newTransfer(String sendKey) {
        return new InventoryTransfer(NUMBER, ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, null, sendKey, SENT_AT,
                SENDER_ID);
    }
}
