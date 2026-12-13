package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-13 (sale discount shares, line net and tax split, discount validation) of the stage 2 test plan in
 * docs/plan.md, section "Etapa 2: pruebas".
 */
class SaleDiscountTest {

    private static final BigDecimal MAX_DISCOUNT = new BigDecimal("100");
    /** The largest discount a cashier may give without a manager, for the flag cases. */
    private static final BigDecimal CASHIER_MAX_DISCOUNT = new BigDecimal("15");

    @Test
    @DisplayName("Shares an amount sale discount over equal lines and gives the cent remainder to the last line")
    void remainderOfSaleDiscountGoesToLastLine() {
        SaleTotals totals = calculate(amount("10.00"), line(1L, "1", "10.00", null), line(2L, "1", "10.00", null),
                line(3L, "1", "10.00", null));

        assertThat(totals.lines()).extracting(CalculatedLine::saleDiscountShare)
                .containsExactly(new BigDecimal("3.33"), new BigDecimal("3.33"), new BigDecimal("3.34"));
        assertThat(totals.lines()).extracting(CalculatedLine::total)
                .containsExactly(new BigDecimal("6.67"), new BigDecimal("6.67"), new BigDecimal("6.66"));
        assertThat(totals.discountTotal()).isEqualTo(new BigDecimal("10.00"));
        assertThat(totals.total()).isEqualTo(new BigDecimal("20.00"));
    }

    @Test
    @DisplayName("Shares the sale discount in proportion to each line after its line discount")
    void amountSaleDiscountIsProportionalToLinesAfterLineDiscount() {
        SaleTotals totals = calculate(amount("20.00"),
                line(1L, "1", "100.00", amount("50.00")), line(2L, "1", "150.00", null));

        assertThat(totals.lines()).extracting(CalculatedLine::saleDiscountShare)
                .containsExactly(new BigDecimal("5.00"), new BigDecimal("15.00"));
        assertThat(totals.lines()).extracting(CalculatedLine::total)
                .containsExactly(new BigDecimal("45.00"), new BigDecimal("135.00"));
        assertThat(totals.discountTotal()).isEqualTo(new BigDecimal("70.00"));
    }

    @Test
    @DisplayName("Takes a percentage sale discount from the lines after their line discounts and shares it the same way")
    void percentageSaleDiscountIsTakenFromLinesAfterLineDiscount() {
        SaleTotals totals = calculate(percent("10"),
                line(1L, "1", "100.00", amount("50.00")), line(2L, "1", "150.00", null));

        assertThat(totals.saleDiscount().value()).isEqualTo(new BigDecimal("10.00"));
        assertThat(totals.lines()).extracting(CalculatedLine::saleDiscountShare)
                .containsExactly(new BigDecimal("5.00"), new BigDecimal("15.00"));
        assertThat(totals.discountTotal()).isEqualTo(new BigDecimal("70.00"));
        assertThat(totals.total()).isEqualTo(new BigDecimal("180.00"));
    }

    @Test
    @DisplayName("Rounds each share half up and gives the last line the difference, so the shares add up")
    void shareRoundsHalfUpAndLastLineAbsorbsDifference() {
        SaleTotals totals = calculate(amount("1.00"), line(1L, "1", "1.00", null), line(2L, "1", "7.00", null));

        assertThat(totals.lines()).extracting(CalculatedLine::saleDiscountShare)
                .containsExactly(new BigDecimal("0.13"), new BigDecimal("0.87"));
        assertThat(totals.lines()).extracting(CalculatedLine::total)
                .containsExactly(new BigDecimal("0.87"), new BigDecimal("6.13"));
        assertThat(totals.discountTotal()).isEqualTo(new BigDecimal("1.00"));
    }

    @Test
    @DisplayName("Gives each line its net as gross minus line discount minus its share, and splits its tax backwards")
    void lineNetIsGrossMinusDiscountsAndTaxIsSplitBackwards() {
        SaleTotals totals = calculate(percent("10"),
                line(1L, "2", "115.00", amount("15.00")), line(2L, "1", "115.00", null));

        CalculatedLine first = totals.lines().get(0);
        assertThat(first.lineDiscount()).isEqualTo(new BigDecimal("15.00"));
        assertThat(first.saleDiscountShare()).isEqualTo(new BigDecimal("21.50"));
        assertThat(first.discountAmount()).isEqualTo(new BigDecimal("36.50"));
        assertThat(first.total()).isEqualTo(new BigDecimal("193.50"));
        assertThat(first.subtotal()).isEqualTo(new BigDecimal("168.26"));
        assertThat(first.taxAmount()).isEqualTo(new BigDecimal("25.24"));

        CalculatedLine second = totals.lines().get(1);
        assertThat(second.lineDiscount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(second.saleDiscountShare()).isEqualTo(new BigDecimal("11.50"));
        assertThat(second.discountAmount()).isEqualTo(new BigDecimal("11.50"));
        assertThat(second.total()).isEqualTo(new BigDecimal("103.50"));
        assertThat(second.subtotal()).isEqualTo(new BigDecimal("90.00"));
        assertThat(second.taxAmount()).isEqualTo(new BigDecimal("13.50"));
    }

    @Test
    @DisplayName("Totals of a sale with line and sale discounts add up to the gross minus all the discounts")
    void saleTotalsAddUpAfterLineAndSaleDiscounts() {
        SaleTotals totals = calculate(percent("10"),
                line(1L, "2", "115.00", amount("15.00")), line(2L, "1", "115.00", null));

        assertThat(totals.subtotal()).isEqualTo(new BigDecimal("300.00"));
        assertThat(totals.discountTotal()).isEqualTo(new BigDecimal("48.00"));
        assertThat(totals.taxableAmount15()).isEqualTo(new BigDecimal("258.26"));
        assertThat(totals.taxTotal()).isEqualTo(new BigDecimal("38.74"));
        assertThat(totals.total()).isEqualTo(new BigDecimal("297.00"));
    }

    @ParameterizedTest(name = "a line of {0} with {1}% discount gives a discount of {2} and a net of {3}")
    @CsvSource({
            "1.00, 12.5, 0.13, 0.87",
            "10.00, 33.33, 3.33, 6.67"
    })
    @DisplayName("Rounds a percentage line discount half up to cents")
    void percentageLineDiscountRoundsHalfUp(String unitPrice, String percent, String discount, String net) {
        SaleTotals totals = calculate(null, line(1L, "1", unitPrice, percent(percent)));

        assertThat(totals.lines().get(0).lineDiscount()).isEqualTo(new BigDecimal(discount));
        assertThat(totals.lines().get(0).total()).isEqualTo(new BigDecimal(net));
    }

    @Test
    @DisplayName("A line discount of 100 percent leaves a zero net with no tax")
    void fullLineDiscountLeavesZeroNet() {
        SaleTotals totals = calculate(null, line(1L, "2", "115.00", percent("100")));

        CalculatedLine only = totals.lines().get(0);
        assertThat(only.lineDiscount()).isEqualTo(new BigDecimal("230.00"));
        assertThat(only.total()).isEqualTo(new BigDecimal("0.00"));
        assertThat(only.taxAmount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(totals.total()).isEqualTo(new BigDecimal("0.00"));
    }

    @ParameterizedTest(name = "a {0} discount of {1} is refused")
    @CsvSource({
            "AMOUNT, -0.01",
            "PERCENTAGE, -1",
            "PERCENTAGE, 100.01"
    })
    @DisplayName("Refuses a discount that is negative, or a percentage above 100")
    void outOfRangeDiscountIsRefused(DiscountType type, String value) {
        assertThatThrownBy(() -> new Discount(type, new BigDecimal(value)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_DISCOUNT"));
    }

    @Test
    @DisplayName("Accepts a zero amount and a 100 percent discount, and keeps the value with two decimals")
    void boundaryDiscountsAreAccepted() {
        assertThat(new Discount(DiscountType.AMOUNT, new BigDecimal("0")).value())
                .isEqualTo(new BigDecimal("0.00"));
        assertThat(new Discount(DiscountType.PERCENTAGE, new BigDecimal("100")).value())
                .isEqualTo(new BigDecimal("100.00"));
        assertThat(new Discount(DiscountType.AMOUNT, new BigDecimal("5")).value())
                .isEqualTo(new BigDecimal("5.00"));
    }

    @Test
    @DisplayName("Refuses a discount that has a type but no value")
    void typeWithoutValueIsRefused() {
        assertThatThrownBy(() -> Discount.of(DiscountType.AMOUNT, null))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_DISCOUNT"));
    }

    @Test
    @DisplayName("Refuses a discount that has a value but no type")
    void valueWithoutTypeIsRefused() {
        assertThatThrownBy(() -> Discount.of(null, new BigDecimal("5")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_DISCOUNT"));
    }

    @Test
    @DisplayName("Returns no discount when neither the type nor the value is given")
    void noTypeAndNoValueMeansNoDiscount() {
        assertThat(Discount.of(null, null)).isNull();
    }

    @Test
    @DisplayName("Refuses a line discount that is greater than the line")
    void lineDiscountAboveLineIsRefused() {
        assertThatThrownBy(() -> calculate(null, line(1L, "2", "115.00", amount("230.01"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DISCOUNT_EXCEEDS_LINE"));
    }

    @Test
    @DisplayName("Measures the sale discount against the lines after their line discounts, and refuses one above them")
    void saleDiscountAboveLinesAfterLineDiscountIsRefused() {
        assertThatThrownBy(() -> calculate(amount("50.01"), line(1L, "1", "100.00", amount("50.00"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DISCOUNT_EXCEEDS_TOTAL"));
    }

    @Test
    @DisplayName("Accepts a sale discount equal to the lines after their line discounts, leaving a zero total")
    void saleDiscountEqualToLinesIsAccepted() {
        SaleTotals totals = calculate(amount("50.00"), line(1L, "1", "100.00", amount("50.00")));

        assertThat(totals.lines().get(0).saleDiscountShare()).isEqualTo(new BigDecimal("50.00"));
        assertThat(totals.total()).isEqualTo(new BigDecimal("0.00"));
    }

    @ParameterizedTest(name = "a line discount of {0} on 100.00 is flagged: {1}")
    @CsvSource({
            "15.00, false",
            "15.01, true"
    })
    @DisplayName("Flags a line whose discount is above the maximum percentage, and not one that is exactly at it")
    void lineDiscountAboveMaximumIsFlagged(String discount, boolean flagged) {
        SaleTotals totals = SaleCalculator.calculate(
                List.of(line(1L, "1", "100.00", amount(discount))), null, CASHIER_MAX_DISCOUNT);

        assertThat(totals.lines().get(0).exceedsMaxDiscount()).isEqualTo(flagged);
        assertThat(totals.exceedsMaxDiscount()).isEqualTo(flagged);
    }

    @ParameterizedTest(name = "a sale discount of {0} on 100.00 is flagged: {1}")
    @CsvSource({
            "15.00, false",
            "15.01, true"
    })
    @DisplayName("Flags a sale whose discount is above the maximum percentage, and not one that is exactly at it")
    void saleDiscountAboveMaximumIsFlagged(String discount, boolean flagged) {
        SaleTotals totals = SaleCalculator.calculate(
                List.of(line(1L, "1", "100.00", null)), amount(discount), CASHIER_MAX_DISCOUNT);

        assertThat(totals.lines().get(0).exceedsMaxDiscount()).isFalse();
        assertThat(totals.exceedsMaxDiscount()).isEqualTo(flagged);
    }

    private static SaleTotals calculate(Discount saleDiscount, PricedLine... lines) {
        return SaleCalculator.calculate(List.of(lines), saleDiscount, MAX_DISCOUNT);
    }

    private static PricedLine line(long productId, String quantity, String unitPrice, Discount discount) {
        return new PricedLine(productId, "SKU-" + productId, "Product " + productId, new BigDecimal(quantity),
                new BigDecimal(unitPrice), null, "ISV15", new BigDecimal("15"), null, false, discount,
                new BigDecimal(unitPrice), false, List.of());
    }

    private static Discount amount(String value) {
        return new Discount(DiscountType.AMOUNT, new BigDecimal(value));
    }

    private static Discount percent(String value) {
        return new Discount(DiscountType.PERCENTAGE, new BigDecimal(value));
    }
}
