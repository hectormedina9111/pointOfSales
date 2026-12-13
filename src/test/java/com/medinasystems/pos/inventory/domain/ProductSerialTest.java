package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class ProductSerialTest {

    private static final long PRODUCT_ID = 50L;
    private static final long CATEGORY_ID = 5L;
    private static final String SERIAL_NUMBER = "SN-1";
    private static final long BRANCH_ID = 1L;
    private static final long OTHER_BRANCH_ID = 2L;
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant SOLD_AT = Instant.parse("2026-12-05T12:00:00Z");
    private static final Instant RETURNED_AT = Instant.parse("2026-12-08T16:00:00Z");

    @Test
    @DisplayName("A new unit is AVAILABLE in its branch, with no sale, no entry history and no equipment data")
    void newUnitIsAvailableWithoutHistory() {
        ProductSerial serial = newUnit();

        assertThat(serial.getStatus()).isEqualTo(SerialStatus.AVAILABLE);
        assertThat(serial.getProductId()).isEqualTo(PRODUCT_ID);
        assertThat(serial.getCategoryId()).isEqualTo(CATEGORY_ID);
        assertThat(serial.getSerialNumber()).isEqualTo(SERIAL_NUMBER);
        assertThat(serial.getBranchId()).isEqualTo(BRANCH_ID);
        assertThat(serial.getReceivedAt()).isEqualTo(RECEIVED_AT);
        assertThat(serial.getSoldAt()).isNull();
        assertThat(serial.getLastSaleId()).isNull();
        assertThat(serial.getEntryMovementId()).isNull();
        assertThat(serial.getSyncedAt()).isNull();
        assertThat(serial.getExternalCode()).isNull();
        assertThat(serial.getAttributes()).isEmpty();
    }

    @Test
    @DisplayName("A sale marks the unit SOLD and keeps its branch, the sale and the date of the sale")
    void sellMarksSoldKeepingBranchAndSale() {
        ProductSerial serial = newUnit();

        serial.sell(900L, SOLD_AT);

        assertThat(serial.getStatus()).isEqualTo(SerialStatus.SOLD);
        assertThat(serial.getSoldAt()).isEqualTo(SOLD_AT);
        assertThat(serial.getLastSaleId()).isEqualTo(900L);
        assertThat(serial.getBranchId()).isEqualTo(BRANCH_ID);
    }

    @Test
    @DisplayName("A sold unit that comes back enters its branch as AVAILABLE and keeps the last sale")
    void soldUnitReturnedBecomesAvailableAgain() {
        ProductSerial serial = newUnit();
        serial.sell(900L, SOLD_AT);

        serial.enter(BRANCH_ID, RETURNED_AT, 777L);

        assertThat(serial.getStatus()).isEqualTo(SerialStatus.AVAILABLE);
        assertThat(serial.getReceivedAt()).isEqualTo(RETURNED_AT);
        assertThat(serial.getEntryMovementId()).isEqualTo(777L);
        assertThat(serial.getSoldAt()).isEqualTo(SOLD_AT);
        assertThat(serial.getLastSaleId()).isEqualTo(900L);
    }

    @Test
    @DisplayName("A dispatched unit is IN_TRANSIT and keeps its origin branch until the destination receives it")
    void dispatchedUnitIsInTransitInOriginBranch() {
        ProductSerial serial = newUnit();

        serial.dispatch();

        assertThat(serial.getStatus()).isEqualTo(SerialStatus.IN_TRANSIT);
        assertThat(serial.getBranchId()).isEqualTo(BRANCH_ID);
    }

    @Test
    @DisplayName("The destination receiving an in-transit unit makes it AVAILABLE in the destination branch")
    void receivedUnitIsAvailableInDestinationBranch() {
        ProductSerial serial = newUnit();
        serial.dispatch();

        serial.enter(OTHER_BRANCH_ID, RETURNED_AT, 888L);

        assertThat(serial.getStatus()).isEqualTo(SerialStatus.AVAILABLE);
        assertThat(serial.getBranchId()).isEqualTo(OTHER_BRANCH_ID);
        assertThat(serial.getEntryMovementId()).isEqualTo(888L);
    }

    @Test
    @DisplayName("A removed unit is REMOVED and keeps its branch and its sale history")
    void removeMarksRemovedKeepingBranch() {
        ProductSerial serial = newUnit();

        serial.remove();

        assertThat(serial.getStatus()).isEqualTo(SerialStatus.REMOVED);
        assertThat(serial.getBranchId()).isEqualTo(BRANCH_ID);
        assertThat(serial.getSoldAt()).isNull();
    }

    @Test
    @DisplayName("Stores the external code and the attributes of the equipment")
    void applyEquipmentStoresCodeAndAttributes() {
        ProductSerial serial = newUnit();

        serial.applyEquipment("EXT-1", Map.of("model", "X200", "capacity", "64"));

        assertThat(serial.getExternalCode()).isEqualTo("EXT-1");
        assertThat(serial.getAttributes()).isEqualTo(Map.of("model", "X200", "capacity", "64"));
    }

    @Test
    @DisplayName("Equipment data without attributes stores no code and empty attributes")
    void applyEquipmentWithoutAttributesUsesEmptyMap() {
        ProductSerial serial = newUnit();

        serial.applyEquipment(null, null);

        assertThat(serial.getExternalCode()).isNull();
        assertThat(serial.getAttributes()).isEmpty();
    }

    @Test
    @DisplayName("Keeps a copy of the attributes, so later changes to the source map do not reach the unit")
    void applyEquipmentCopiesAttributes() {
        ProductSerial serial = newUnit();
        Map<String, Object> source = new HashMap<>();
        source.put("model", "X200");

        serial.applyEquipment("EXT-1", source);
        source.put("color", "red");

        assertThat(serial.getAttributes()).isEqualTo(Map.of("model", "X200"));
    }

    @Test
    @DisplayName("Serial statuses are AVAILABLE, SOLD, IN_TRANSIT and REMOVED, in that order")
    void serialStatusValues() {
        assertThat(SerialStatus.values()).containsExactly(SerialStatus.AVAILABLE, SerialStatus.SOLD,
                SerialStatus.IN_TRANSIT, SerialStatus.REMOVED);
    }

    private static ProductSerial newUnit() {
        return new ProductSerial(PRODUCT_ID, CATEGORY_ID, SERIAL_NUMBER, BRANCH_ID, RECEIVED_AT);
    }
}
