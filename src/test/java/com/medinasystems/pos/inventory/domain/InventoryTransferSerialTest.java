package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class InventoryTransferSerialTest {

    @Test
    @DisplayName("A serial sent in a line keeps its number, equipment data and attributes, and starts not received")
    void addSerialKeepsDataAndStartsNotReceived() {
        InventoryTransferSerial serial = newLine().addSerial("SN-1", "EXT-1", Map.of("model", "X200"));

        assertThat(serial.getSerialNumber()).isEqualTo("SN-1");
        assertThat(serial.getExternalCode()).isEqualTo("EXT-1");
        assertThat(serial.getAttributes()).isEqualTo(Map.of("model", "X200"));
        assertThat(serial.isReceived()).isFalse();
    }

    @Test
    @DisplayName("A serial without external code or attributes has no code and empty attributes")
    void addSerialWithoutCodeOrAttributesHasEmptyAttributes() {
        InventoryTransferSerial serial = newLine().addSerial("SN-2", null, null);

        assertThat(serial.getExternalCode()).isNull();
        assertThat(serial.getAttributes()).isEmpty();
        assertThat(serial.isReceived()).isFalse();
    }

    @Test
    @DisplayName("Keeps a copy of the attributes, so later changes to the source map do not reach the serial")
    void addSerialCopiesAttributes() {
        Map<String, Object> source = new HashMap<>();
        source.put("model", "X200");
        InventoryTransferSerial serial = newLine().addSerial("SN-3", "EXT-3", source);

        source.put("color", "red");

        assertThat(serial.getAttributes()).isEqualTo(Map.of("model", "X200"));
    }

    @Test
    @DisplayName("Marks the unit as received or not received, and can change its mind")
    void markReceivedSetsFlagInBothDirections() {
        InventoryTransferSerial serial = newLine().addSerial("SN-4", null, null);

        serial.markReceived(true);
        assertThat(serial.isReceived()).isTrue();

        serial.markReceived(false);
        assertThat(serial.isReceived()).isFalse();
    }

    private static InventoryTransferLine newLine() {
        InventoryTransfer transfer = new InventoryTransfer("TRF-000001", 1L, 2L, null, "send-key-1",
                Instant.parse("2026-12-12T15:00:00Z"), 10L);
        return transfer.addLine(100L, new BigDecimal("1"), new BigDecimal("10.0000"));
    }
}
