package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.medinasystems.pos.inventory.StockMovementType;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class InventoryDocumentTypeTest {

    @ParameterizedTest(name = "{0} starts document numbers with {1}")
    @CsvSource({
            "ENTRY, IN",
            "EXIT, OUT",
            "ADJUSTMENT, ADJ"
    })
    @DisplayName("Each document type has the prefix of its number")
    void prefixStartsDocumentNumber(InventoryDocumentType type, String prefix) {
        assertThat(type.prefix()).isEqualTo(prefix);
    }

    @ParameterizedTest(name = "{0} creates a {1} movement")
    @CsvSource({
            "ENTRY, ENTRY",
            "EXIT, EXIT",
            "ADJUSTMENT, ADJUSTMENT"
    })
    @DisplayName("Each document type creates the movement type of its kind")
    void movementTypeMatchesDocumentType(InventoryDocumentType type, StockMovementType movementType) {
        assertThat(type.movementType()).isEqualTo(movementType);
    }

    @ParameterizedTest(name = "{0} requires a reason: {1}")
    @CsvSource({
            "ENTRY, false",
            "EXIT, true",
            "ADJUSTMENT, true"
    })
    @DisplayName("Exits and adjustments require a reason, entries do not")
    void requiresReasonExceptForEntries(InventoryDocumentType type, boolean expected) {
        assertThat(type.requiresReason()).isEqualTo(expected);
    }

    @Test
    @DisplayName("Document types are ENTRY, EXIT and ADJUSTMENT, in that order")
    void documentTypeValues() {
        assertThat(InventoryDocumentType.values()).containsExactly(InventoryDocumentType.ENTRY,
                InventoryDocumentType.EXIT, InventoryDocumentType.ADJUSTMENT);
    }
}
