package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-08 (returns, quantity part) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class ReturnCalculatorTest {

    private static final long LINE_ID = 1L;
    private static final long SERIAL_LINE_ID = 2L;

    @Test
    @DisplayName("Returns part of a line and refunds its share of the total, tax included")
    void partOfLineRefundsItsShare() {
        ReturnSourceLine line = line(LINE_ID, "4", "0", "4", "460.00", "15");

        ReturnTotals totals = calculate(line, request(LINE_ID, "1"));

        assertThat(totals.total()).isEqualTo(new BigDecimal("115.00"));
        assertThat(totals.taxableAmount15()).isEqualTo(new BigDecimal("100.00"));
        assertThat(totals.taxTotal()).isEqualTo(new BigDecimal("15.00"));
        CalculatedReturnLine returned = totals.lines().get(0);
        assertThat(returned.total()).isEqualTo(new BigDecimal("115.00"));
        assertThat(returned.subtotal()).isEqualTo(new BigDecimal("100.00"));
        assertThat(returned.taxAmount()).isEqualTo(new BigDecimal("15.00"));
    }

    @Test
    @DisplayName("Returning the whole remaining quantity refunds the total minus what was already refunded")
    void wholeRemainingQuantityRefundsTotalMinusRefunded() {
        ReturnSourceLine line = line(LINE_ID, "3", "1", "2", "100.00", "15");

        ReturnTotals totals = calculate(line, request(LINE_ID, "2"), Map.of(LINE_ID, new BigDecimal("33.33")));

        assertThat(totals.total()).isEqualTo(new BigDecimal("66.67"));
        assertThat(totals.lines().get(0).subtotal()).isEqualTo(new BigDecimal("57.97"));
        assertThat(totals.lines().get(0).taxAmount()).isEqualTo(new BigDecimal("8.70"));
    }

    @Test
    @DisplayName("Accepts a return of exactly the quantity that is still returnable")
    void exactlyReturnableQuantityIsAccepted() {
        ReturnSourceLine line = line(LINE_ID, "5", "0", "2", "230.00", "15");

        ReturnTotals totals = calculate(line, request(LINE_ID, "2"));

        assertThat(totals.total()).isEqualTo(new BigDecimal("92.00"));
    }

    @Test
    @DisplayName("Rejects a return above the quantity sold")
    void quantityAboveSoldIsRejected() {
        ReturnSourceLine line = line(LINE_ID, "2", "0", "2", "100.00", "15");

        assertThatThrownBy(() -> calculate(line, request(LINE_ID, "3")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RETURN_QUANTITY_EXCEEDED"));
    }

    @Test
    @DisplayName("Rejects a return above the quantity left after earlier returns")
    void quantityAboveLeftAfterEarlierReturnsIsRejected() {
        ReturnSourceLine line = line(LINE_ID, "5", "4", "1", "100.00", "15");

        assertThatThrownBy(() -> calculate(line, request(LINE_ID, "2")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RETURN_QUANTITY_EXCEEDED"));
    }

    @Test
    @DisplayName("Rejects a return above the returnable quantity when other claims hold units")
    void quantityAboveReturnableWhenClaimsHoldUnitsIsRejected() {
        ReturnSourceLine line = line(LINE_ID, "5", "0", "2", "230.00", "15");

        assertThatThrownBy(() -> calculate(line, request(LINE_ID, "3")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RETURN_QUANTITY_EXCEEDED"));
    }

    @Test
    @DisplayName("Rejects a return when the sale is not paid or returned")
    void saleNotReturnableIsRejected() {
        ReturnSourceLine line = line(LINE_ID, "2", "0", "2", "100.00", "15");

        assertThatThrownBy(() -> ReturnCalculator.calculate(false, List.of(line),
                List.of(request(LINE_ID, "1")), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RETURN_NOT_ALLOWED"));
    }

    @ParameterizedTest(name = "requested list {0} is rejected")
    @DisplayName("Rejects a return without lines when the list is empty or null")
    @ValueSource(strings = {"empty", "null"})
    void noRequestedLinesIsRejected(String kind) {
        ReturnSourceLine line = line(LINE_ID, "2", "0", "2", "100.00", "15");
        List<ReturnLineRequest> requested = "null".equals(kind) ? null : List.of();

        assertThatThrownBy(() -> ReturnCalculator.calculate(true, List.of(line), requested, Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RETURN_LINES_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects the same original line returned twice in one return")
    void sameLineTwiceIsRejected() {
        ReturnSourceLine line = line(LINE_ID, "4", "0", "4", "460.00", "15");

        assertThatThrownBy(() -> ReturnCalculator.calculate(true, List.of(line),
                List.of(request(LINE_ID, "1"), request(LINE_ID, "1")), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_RETURN_LINE"));
    }

    @Test
    @DisplayName("Rejects a line that is not part of the original sale")
    void unknownLineIsRejected() {
        ReturnSourceLine line = line(LINE_ID, "4", "0", "4", "460.00", "15");

        assertThatThrownBy(() -> calculate(line, request(99L, "1")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RETURN_LINE_NOT_FOUND"));
    }

    @ParameterizedTest(name = "quantity {0} is rejected")
    @ValueSource(strings = {"0", "-1"})
    @DisplayName("Rejects a returned quantity that is zero or negative")
    void zeroOrNegativeQuantityIsRejected(String quantity) {
        ReturnSourceLine line = line(LINE_ID, "4", "0", "4", "460.00", "15");

        assertThatThrownBy(() -> calculate(line, request(LINE_ID, quantity)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
    }

    @Test
    @DisplayName("Rejects a returned quantity that is missing")
    void nullQuantityIsRejected() {
        ReturnSourceLine line = line(LINE_ID, "4", "0", "4", "460.00", "15");

        assertThatThrownBy(() -> ReturnCalculator.calculate(true, List.of(line),
                List.of(new ReturnLineRequest(LINE_ID, null)), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
    }

    @Test
    @DisplayName("Returns an exempt line as exempt amount with no tax")
    void exemptLineHasNoTax() {
        ReturnSourceLine line = line(LINE_ID, "2", "0", "2", "100.00", "0");

        ReturnTotals totals = calculate(line, request(LINE_ID, "1"));

        assertThat(totals.exemptAmount()).isEqualTo(new BigDecimal("50.00"));
        assertThat(totals.taxableAmount15()).isEqualTo(new BigDecimal("0.00"));
        assertThat(totals.taxTotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(totals.total()).isEqualTo(new BigDecimal("50.00"));
    }

    @Test
    @DisplayName("Returns a serial unit with the serial number that was sold")
    void serialUnitReturnsItsSerialNumber() {
        ReturnSourceLine line = serialLine();

        ReturnTotals totals = calculate(line, serialRequest("1", "A1"));

        assertThat(totals.total()).isEqualTo(new BigDecimal("115.00"));
        assertThat(totals.lines().get(0).serialNumbers()).containsExactly("A1");
    }

    @Test
    @DisplayName("Rejects a serial unit whose serial number was not returnable in the line")
    void serialNotReturnableIsRejected() {
        ReturnSourceLine line = serialLine();

        assertThatThrownBy(() -> calculate(line, serialRequest("1", "Z9")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIAL_NOT_FOUND"));
    }

    @Test
    @DisplayName("Rejects a serial return with one serial number for two units")
    void serialCountMismatchIsRejected() {
        ReturnSourceLine line = serialLine();

        assertThatThrownBy(() -> calculate(line, serialRequest("2", "A1")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIAL_COUNT_MISMATCH"));
    }

    private static ReturnTotals calculate(ReturnSourceLine line, ReturnLineRequest request) {
        return calculate(line, request, Map.of());
    }

    private static ReturnTotals calculate(ReturnSourceLine line, ReturnLineRequest request,
                                          Map<Long, BigDecimal> refunded) {
        return ReturnCalculator.calculate(true, List.of(line), List.of(request), refunded);
    }

    private static ReturnLineRequest request(long lineId, String quantity) {
        return new ReturnLineRequest(lineId, new BigDecimal(quantity));
    }

    private static ReturnLineRequest serialRequest(String quantity, String... serials) {
        return new ReturnLineRequest(SERIAL_LINE_ID, new BigDecimal(quantity), List.of(serials));
    }

    private static ReturnSourceLine line(long id, String quantity, String returned, String returnable, String total,
                                         String taxRate) {
        return new ReturnSourceLine(id, 10L, "SKU-1", "Product", new BigDecimal(quantity),
                new BigDecimal(returned), new BigDecimal(returnable), new BigDecimal(total), null, null, "ISV15",
                new BigDecimal(taxRate), null, null, false, false, List.of(), List.of(), "NONE");
    }

    /** A line of two serial units sold for 230.00, both still returnable, one line of a product in manual serial mode. */
    private static ReturnSourceLine serialLine() {
        List<String> serials = List.of("A1", "A2");
        return new ReturnSourceLine(SERIAL_LINE_ID, 20L, "SKU-2", "Phone", new BigDecimal("2"), BigDecimal.ZERO,
                new BigDecimal("2"), new BigDecimal("230.00"), null, null, "ISV15", new BigDecimal("15"), null, null,
                false, true, serials, serials, "MANUAL");
    }
}
