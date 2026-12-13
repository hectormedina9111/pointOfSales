package com.medinasystems.pos.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Covers UT-14 (manual serial numbers are not repeated) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class SerialNumbersTest {

    @Test
    @DisplayName("A null list of serial numbers means none")
    void nullListMeansNoSerials() {
        assertThat(SerialNumbers.normalize(null)).isEmpty();
    }

    @Test
    @DisplayName("An empty list of serial numbers stays empty")
    void emptyListStaysEmpty() {
        assertThat(SerialNumbers.normalize(List.of())).isEmpty();
    }

    @Test
    @DisplayName("Trims the surrounding spaces of each serial number and keeps the order given")
    void trimsAndKeepsOrder() {
        List<String> serials = SerialNumbers.normalize(List.of(" B2 ", "\tA1\n", "C3"));

        assertThat(serials).containsExactly("B2", "A1", "C3");
    }

    @Test
    @DisplayName("The normalized list cannot be changed")
    void normalizedListIsImmutable() {
        List<String> serials = SerialNumbers.normalize(List.of("A1"));

        assertThatThrownBy(() -> serials.add("B2")).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest(name = "blank serial {0} is rejected")
    @DisplayName("Rejects a blank serial number")
    @ValueSource(strings = {"", "   ", "\t"})
    void blankSerialIsRejected(String blank) {
        assertThatThrownBy(() -> SerialNumbers.normalize(List.of("A1", blank)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIALS_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a missing serial number inside the list")
    void nullSerialIsRejected() {
        assertThatThrownBy(() -> SerialNumbers.normalize(Arrays.asList("A1", null)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIALS_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a serial number repeated in the same line, once it is trimmed")
    void repeatedSerialIsRejected() {
        assertThatThrownBy(() -> SerialNumbers.normalize(List.of("A1", "B2", " A1 ")))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("DUPLICATE_SERIAL");
                    assertThat(e.getArguments()).containsExactly("A1");
                });
    }

    @Test
    @DisplayName("Serial numbers that differ only in case are not repeated")
    void caseDifferenceIsNotARepetition() {
        List<String> serials = SerialNumbers.normalize(List.of("ab12", "AB12"));

        assertThat(serials).containsExactly("ab12", "AB12");
    }

    @Test
    @DisplayName("Accepts a serial number of exactly the maximum length")
    void maxLengthSerialIsAccepted() {
        String longest = "X".repeat(SerialNumbers.MAX_LENGTH);

        assertThat(SerialNumbers.normalize(List.of(longest))).containsExactly(longest);
    }

    @Test
    @DisplayName("The maximum length of a serial number is 100 characters")
    void maxLengthIsOneHundred() {
        assertThat(SerialNumbers.MAX_LENGTH).isEqualTo(100);
    }

    @ParameterizedTest(name = "quantity {0} is whole")
    @DisplayName("Accepts a whole quantity of a serial product")
    @ValueSource(strings = {"0", "1", "3.000", "-2", "100"})
    void wholeQuantityIsAccepted(String quantity) {
        assertThatCode(() -> SerialNumbers.requireWhole(new BigDecimal(quantity))).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "quantity {0} is fractional")
    @DisplayName("Rejects a fractional quantity of a serial product")
    @ValueSource(strings = {"1.5", "0.001", "-2.25"})
    void fractionalQuantityIsRejected(String quantity) {
        assertThatThrownBy(() -> SerialNumbers.requireWhole(new BigDecimal(quantity)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("FRACTIONAL_SERIAL_QUANTITY"));
    }

    @ParameterizedTest(name = "quantity {0} with {1} serial numbers matches")
    @DisplayName("Accepts a quantity equal to the number of serial numbers, with or without sign")
    @CsvSource({"2,2", "2.000,2", "0,0", "-3,3", "-1,1"})
    void matchingCountIsAccepted(String quantity, int serials) {
        assertThatCode(() -> SerialNumbers.requireCount(new BigDecimal(quantity), serials))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "quantity {0} with {1} serial numbers does not match")
    @DisplayName("Rejects a quantity that differs from the number of serial numbers")
    @CsvSource({"3,2", "1,0", "0,1", "2.5,2"})
    void mismatchedCountIsRejected(String quantity, int serials) {
        assertThatThrownBy(() -> SerialNumbers.requireCount(new BigDecimal(quantity), serials))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIAL_COUNT_MISMATCH"));
    }

    @Test
    @DisplayName("The count mismatch names the quantity without trailing zeros and the number of serial numbers")
    void countMismatchArgumentsAreQuantityAndSerials() {
        assertThatThrownBy(() -> SerialNumbers.requireCount(new BigDecimal("3.000"), 2))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getArguments()).containsExactly("3", 2));
    }

    @Test
    @DisplayName("One serial number per unit is accepted")
    void onePerUnitIsAccepted() {
        assertThatCode(() -> SerialNumbers.requireOnePerUnit(new BigDecimal("2"), List.of("A1", "B2")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A product with serial numbers needs at least one serial number to be sold")
    void onePerUnitRequiresSerials() {
        assertThatThrownBy(() -> SerialNumbers.requireOnePerUnit(new BigDecimal("2"), List.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIALS_REQUIRED"));
    }

    @Test
    @DisplayName("A zero quantity without serial numbers is still rejected when a unit moves")
    void zeroQuantityWithoutSerialsIsRejected() {
        assertThatThrownBy(() -> SerialNumbers.requireOnePerUnit(BigDecimal.ZERO, List.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIALS_REQUIRED"));
    }

    @Test
    @DisplayName("A fractional quantity is reported before a missing serial number")
    void fractionalQuantityIsCheckedFirst() {
        assertThatThrownBy(() -> SerialNumbers.requireOnePerUnit(new BigDecimal("1.5"), List.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("FRACTIONAL_SERIAL_QUANTITY"));
    }

    @Test
    @DisplayName("Rejects a quantity whose number of units differs from the serial numbers given")
    void onePerUnitRejectsCountMismatch() {
        assertThatThrownBy(() -> SerialNumbers.requireOnePerUnit(new BigDecimal("2"), List.of("A1")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIAL_COUNT_MISMATCH"));
    }
}
