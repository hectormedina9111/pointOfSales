package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-07 (exclusive invoice) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class SaleCalculatorExclusiveInvoiceTest {

    private static final BigDecimal MAX_DISCOUNT_PERCENT = new BigDecimal("10");
    private static final BigDecimal PRICE = new BigDecimal("115.00");
    private static final BigDecimal RATE = new BigDecimal("15");

    private static final long EXCLUSIVE_PRODUCT = 1L;
    private static final long OTHER_EXCLUSIVE_PRODUCT = 2L;
    private static final long NORMAL_PRODUCT = 3L;

    @Test
    @DisplayName("Accepts a sale with one exclusive invoice product and marks the sale as exclusive")
    void exclusiveProductAloneIsAccepted() {
        SaleTotals totals = SaleCalculator.calculate(
                List.of(line(EXCLUSIVE_PRODUCT, true)), null, MAX_DISCOUNT_PERCENT);

        assertThat(totals.exclusive()).isTrue();
        assertThat(totals.total()).isEqualByComparingTo("115.00");
    }

    @Test
    @DisplayName("Rejects an exclusive product followed by a normal product in the same sale")
    void exclusiveThenNormalProductIsRejected() {
        assertThatThrownBy(() -> SaleCalculator.calculate(
                List.of(line(EXCLUSIVE_PRODUCT, true), line(NORMAL_PRODUCT, false)), null, MAX_DISCOUNT_PERCENT))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("EXCLUSIVE_PRODUCT_MIXED"));
    }

    @Test
    @DisplayName("Rejects a normal product followed by an exclusive product in the same sale")
    void normalThenExclusiveProductIsRejected() {
        assertThatThrownBy(() -> SaleCalculator.calculate(
                List.of(line(NORMAL_PRODUCT, false), line(EXCLUSIVE_PRODUCT, true)), null, MAX_DISCOUNT_PERCENT))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("EXCLUSIVE_PRODUCT_MIXED"));
    }

    @Test
    @DisplayName("Rejects two different exclusive invoice products in the same sale")
    void twoDifferentExclusiveProductsAreRejected() {
        assertThatThrownBy(() -> SaleCalculator.calculate(
                List.of(line(EXCLUSIVE_PRODUCT, true), line(OTHER_EXCLUSIVE_PRODUCT, true)),
                null, MAX_DISCOUNT_PERCENT))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("EXCLUSIVE_PRODUCT_MIXED"));
    }

    @Test
    @DisplayName("Accepts the same exclusive product in two lines and marks the sale as exclusive")
    void sameExclusiveProductInTwoLinesIsAccepted() {
        SaleTotals totals = SaleCalculator.calculate(
                List.of(line(EXCLUSIVE_PRODUCT, true), line(EXCLUSIVE_PRODUCT, true)),
                null, MAX_DISCOUNT_PERCENT);

        assertThat(totals.exclusive()).isTrue();
        assertThat(totals.total()).isEqualByComparingTo("230.00");
    }

    @Test
    @DisplayName("Rejects the same exclusive product in two lines together with a normal product")
    void sameExclusiveProductWithNormalProductIsRejected() {
        assertThatThrownBy(() -> SaleCalculator.calculate(
                List.of(line(EXCLUSIVE_PRODUCT, true), line(EXCLUSIVE_PRODUCT, true), line(NORMAL_PRODUCT, false)),
                null, MAX_DISCOUNT_PERCENT))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("EXCLUSIVE_PRODUCT_MIXED"));
    }

    @Test
    @DisplayName("Accepts several normal products and does not mark the sale as exclusive")
    void normalProductsAreNotExclusive() {
        SaleTotals totals = SaleCalculator.calculate(
                List.of(line(NORMAL_PRODUCT, false), line(OTHER_EXCLUSIVE_PRODUCT, false)),
                null, MAX_DISCOUNT_PERCENT);

        assertThat(totals.exclusive()).isFalse();
        assertThat(totals.total()).isEqualByComparingTo("230.00");
    }

    private static PricedLine line(long productId, boolean requiresExclusiveInvoice) {
        return new PricedLine(productId, "SKU-" + productId, "Product " + productId, BigDecimal.ONE, PRICE, null,
                "ISV15", RATE, null, requiresExclusiveInvoice, null, PRICE, false, null);
    }
}
