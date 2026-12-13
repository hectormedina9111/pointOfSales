package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-05 (weighted average cost) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class StockCalculatorTest {

    @Test
    @DisplayName("Gives an average of 110.0000 after entries of 10 at 100.0000 and 10 at 120.0000")
    void acceptanceCriterionGivesAverageOfOneHundredTen() {
        BigDecimal first = StockCalculator.averageAfterEntry(BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("10"), new BigDecimal("100.0000"));
        BigDecimal second = StockCalculator.averageAfterEntry(new BigDecimal("10"), first,
                new BigDecimal("10"), new BigDecimal("120.0000"));

        assertThat(first).isEqualTo(new BigDecimal("100.0000"));
        assertThat(second).isEqualTo(new BigDecimal("110.0000"));
    }

    @ParameterizedTest(name = "{0} at {1} then {2} at {3} gives {4}")
    @CsvSource({
            "3, 10.0000, 7, 20.0000, 17.0000",
            "2.5, 40.0000, 1.5, 48.0000, 43.0000",
            "10, 100.0000, 5, 100.0000, 100.0000"
    })
    @DisplayName("Weights each cost by its quantity, including decimal quantities")
    void weightedAverageFollowsFormula(String quantityBefore, String averageBefore, String entered,
                                       String unitCost, String expected) {
        BigDecimal average = StockCalculator.averageAfterEntry(new BigDecimal(quantityBefore),
                new BigDecimal(averageBefore), new BigDecimal(entered), new BigDecimal(unitCost));

        assertThat(average).isEqualTo(new BigDecimal(expected));
    }

    @Test
    @DisplayName("Keeps the average when the entry cost equals the average")
    void entryAtAverageCostKeepsAverage() {
        BigDecimal average = StockCalculator.averageAfterEntry(new BigDecimal("10"),
                new BigDecimal("100.0000"), new BigDecimal("5"), new BigDecimal("100.0000"));

        assertThat(average).isEqualTo(new BigDecimal("100.0000"));
    }

    @Test
    @DisplayName("Gives 10.2500 after 3 at 10.0000 and 1 more at 11.0000, keeping four decimals")
    void unevenEntryKeepsFourDecimals() {
        BigDecimal average = StockCalculator.averageAfterEntry(new BigDecimal("3"),
                new BigDecimal("10.0000"), new BigDecimal("1"), new BigDecimal("11.0000"));

        assertThat(average).isEqualTo(new BigDecimal("10.2500"));
        assertThat(average.scale()).isEqualTo(StockCalculator.COST_SCALE);
    }

    @Test
    @DisplayName("Rounds the average HALF_UP at four decimals: 1.00005 becomes 1.0001")
    void averageRoundsHalfUpAtFourDecimals() {
        BigDecimal average = StockCalculator.averageAfterEntry(new BigDecimal("3"),
                new BigDecimal("1.0000"), new BigDecimal("3"), new BigDecimal("1.0001"));

        assertThat(average).isEqualTo(new BigDecimal("1.0001"));
    }

    @Test
    @DisplayName("Takes the entry cost as the average when the stock before was zero")
    void zeroStockTakesEntryCost() {
        BigDecimal average = StockCalculator.averageAfterEntry(BigDecimal.ZERO,
                new BigDecimal("80.0000"), new BigDecimal("7"), new BigDecimal("45.5"));

        assertThat(average).isEqualTo(new BigDecimal("45.5000"));
    }

    @Test
    @DisplayName("Takes the entry cost as the average when the stock before was negative")
    void negativeStockTakesEntryCost() {
        BigDecimal average = StockCalculator.averageAfterEntry(new BigDecimal("-2"),
                new BigDecimal("50.0000"), new BigDecimal("5"), new BigDecimal("60.0000"));

        assertThat(average).isEqualTo(new BigDecimal("60.0000"));
    }

    @ParameterizedTest(name = "quantity {0} with decimals allowed {1} is returned as {2}")
    @CsvSource({
            "2.5, true, 2.500",
            "2.0000, true, 2.000",
            "4, true, 4.000",
            "3.000, false, 3"
    })
    @DisplayName("Returns the quantity with the scale of its unit")
    void quantityGetsUnitScale(String quantity, boolean allowsDecimals, String expected) {
        BigDecimal result = StockCalculator.quantity(new BigDecimal(quantity), allowsDecimals);

        assertThat(result).isEqualTo(new BigDecimal(expected));
    }

    @Test
    @DisplayName("Rejects a quantity with decimals on a unit that does not allow them")
    void decimalQuantityOnWholeUnitIsRejected() {
        assertThatThrownBy(() -> StockCalculator.quantity(new BigDecimal("2.5"), false))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("QUANTITY_PRECISION_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("Rejects a quantity with more than three decimals")
    void quantityWithFourDecimalsIsRejected() {
        assertThatThrownBy(() -> StockCalculator.quantity(new BigDecimal("2.0005"), true))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("QUANTITY_PRECISION_NOT_ALLOWED"));
    }

    @ParameterizedTest(name = "cost {0} is returned as {1}")
    @CsvSource({
            "10.5, 10.5000",
            "1.00004, 1.0000",
            "1.00005, 1.0001"
    })
    @DisplayName("Returns a cost with four decimals, rounded HALF_UP")
    void costGetsFourDecimalsHalfUp(String cost, String expected) {
        BigDecimal result = StockCalculator.cost(new BigDecimal(cost));

        assertThat(result).isEqualTo(new BigDecimal(expected));
    }
}
