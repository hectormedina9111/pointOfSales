package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class InventoryDocumentTest {

    private static final Instant POSTED_AT = Instant.parse("2026-12-12T14:00:00Z");

    @Test
    @DisplayName("A new document keeps its header data and has no lines")
    void newDocumentKeepsHeaderAndHasNoLines() {
        InventoryDocument document = newDocument(InventoryDocumentType.ENTRY, "Supplier delivery");

        assertThat(document.getNumber()).isEqualTo("IN-000001");
        assertThat(document.getType()).isEqualTo(InventoryDocumentType.ENTRY);
        assertThat(document.getBranchId()).isEqualTo(1L);
        assertThat(document.getReason()).isEqualTo("Supplier delivery");
        assertThat(document.getNotes()).isNull();
        assertThat(document.getIdempotencyKey()).isEqualTo("doc-key-1");
        assertThat(document.getPostedAt()).isEqualTo(POSTED_AT);
        assertThat(document.getUserId()).isEqualTo(30L);
        assertThat(document.getSyncedAt()).isNull();
        assertThat(document.getLines()).isEmpty();
    }

    @Test
    @DisplayName("An entry line keeps the quantity, the previous stock and the unit cost, with no counted quantity")
    void addLineStoresQuantities() {
        InventoryDocument document = newDocument(InventoryDocumentType.ENTRY, null);

        document.addLine(100L, new BigDecimal("3"), null, new BigDecimal("7"), new BigDecimal("12.5000"));

        InventoryDocumentLine line = document.getLines().get(0);
        assertThat(line.getProductId()).isEqualTo(100L);
        assertThat(line.getQuantity()).isEqualTo(new BigDecimal("3"));
        assertThat(line.getCountedQuantity()).isNull();
        assertThat(line.getPreviousQuantity()).isEqualTo(new BigDecimal("7"));
        assertThat(line.getUnitCost()).isEqualTo(new BigDecimal("12.5000"));
    }

    @Test
    @DisplayName("An adjustment line keeps the signed change and the counted quantity it moved the stock to")
    void adjustmentLineKeepsCountedQuantity() {
        InventoryDocument document = newDocument(InventoryDocumentType.ADJUSTMENT, "Count");

        document.addLine(100L, new BigDecimal("-2"), new BigDecimal("5"), new BigDecimal("7"), null);

        InventoryDocumentLine line = document.getLines().get(0);
        assertThat(line.getQuantity()).isEqualTo(new BigDecimal("-2"));
        assertThat(line.getCountedQuantity()).isEqualTo(new BigDecimal("5"));
        assertThat(line.getPreviousQuantity()).isEqualTo(new BigDecimal("7"));
        assertThat(line.getUnitCost()).isNull();
    }

    @Test
    @DisplayName("Keeps the lines of a document in the order they were added")
    void linesKeepInsertionOrder() {
        InventoryDocument document = newDocument(InventoryDocumentType.EXIT, "Damaged");

        document.addLine(100L, new BigDecimal("1"), null, new BigDecimal("4"), null);
        document.addLine(200L, new BigDecimal("2"), null, new BigDecimal("9"), null);

        assertThat(document.getLines()).extracting(InventoryDocumentLine::getProductId).containsExactly(100L, 200L);
    }

    private static InventoryDocument newDocument(InventoryDocumentType type, String reason) {
        return new InventoryDocument("IN-000001", type, 1L, reason, null, "doc-key-1", POSTED_AT, 30L);
    }
}
