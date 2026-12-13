package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Covers UT-13 (refund of a discounted line in a return) of the stage 2 test plan in docs/plan.md, section
 * "Etapa 2: pruebas".
 *
 * <p>The sold line is 3 units at 40.00 with a 10 percent line discount (12.00) and a sale discount of 8.00, so its net
 * total is 100.00, tax included. Each return refunds the prorated net amount of that line.
 */
class DiscountedReturnTest {

    private static final long LINE_ID = 1L;
    private static final BigDecimal MAX_DISCOUNT = new BigDecimal("100");
    private static final BigDecimal NET = new BigDecimal("100.00");

    @Test
    @DisplayName("A line sold with a line and a sale discount refunds its prorated net total when one unit comes back")
    void discountedSaleLineRefundsProratedNet() {
        SaleTotals sale = SaleCalculator.calculate(List.of(soldLine()),
                new Discount(DiscountType.AMOUNT, new BigDecimal("8.00")), MAX_DISCOUNT);
        BigDecimal net = sale.lines().get(0).total();
        assertThat(net).isEqualTo(new BigDecimal("100.00"));

        ReturnTotals totals = ReturnCalculator.calculate(true, List.of(sourceLine(net, "0", "3")),
                List.of(new ReturnLineRequest(LINE_ID, new BigDecimal("1"))), Map.of());

        assertThat(totals.total()).isEqualTo(new BigDecimal("33.33"));
    }

    @ParameterizedTest(name = "returning {0} of 3 units of a 100.00 net line refunds {1}")
    @CsvSource({
            "1, 33.33",
            "2, 66.67",
            "3, 100.00"
    })
    @DisplayName("Refunds the prorated net amount HALF_UP for the quantity returned")
    void refundIsProratedHalfUp(String quantity, String refund) {
        ReturnTotals totals = ReturnCalculator.calculate(true, List.of(sourceLine(NET, "0", "3")),
                List.of(new ReturnLineRequest(LINE_ID, new BigDecimal(quantity))), Map.of());

        assertThat(totals.total()).isEqualTo(new BigDecimal(refund));
        assertThat(totals.lines().get(0).total()).isEqualTo(new BigDecimal(refund));
    }

    @Test
    @DisplayName("Splits the refund of a prorated line into taxable base and tax that add up to the refund")
    void prorationSplitsTaxBackwards() {
        ReturnTotals totals = ReturnCalculator.calculate(true, List.of(sourceLine(NET, "0", "3")),
                List.of(new ReturnLineRequest(LINE_ID, new BigDecimal("1"))), Map.of());

        assertThat(totals.subtotal()).isEqualTo(new BigDecimal("28.98"));
        assertThat(totals.taxTotal()).isEqualTo(new BigDecimal("4.35"));
        assertThat(totals.taxableAmount15()).isEqualTo(new BigDecimal("28.98"));
        assertThat(totals.subtotal().add(totals.taxTotal())).isEqualTo(totals.total());
    }

    @Test
    @DisplayName("Three partial returns of one unit each refund the whole net amount, the last one takes the remainder")
    void threePartialReturnsRefundExactlyTheNet() {
        ReturnTotals first = refund("0", "3", "1", Map.of());
        ReturnTotals second = refund("1", "2", "1", Map.of(LINE_ID, new BigDecimal("33.33")));
        ReturnTotals third = refund("2", "1", "1", Map.of(LINE_ID, new BigDecimal("66.66")));

        assertThat(first.total()).isEqualTo(new BigDecimal("33.33"));
        assertThat(second.total()).isEqualTo(new BigDecimal("33.33"));
        assertThat(third.total()).isEqualTo(new BigDecimal("33.34"));
        assertThat(first.total().add(second.total()).add(third.total())).isEqualTo(NET);
        assertThat(third.subtotal()).isEqualTo(new BigDecimal("28.99"));
        assertThat(third.taxTotal()).isEqualTo(new BigDecimal("4.35"));
    }

    @Test
    @DisplayName("A return of two units followed by the last unit refunds the remainder of the net amount")
    void twoThenRemainingUnitRefundsRemainder() {
        ReturnTotals first = refund("0", "3", "2", Map.of());
        ReturnTotals second = refund("2", "1", "1", Map.of(LINE_ID, new BigDecimal("66.67")));

        assertThat(first.total()).isEqualTo(new BigDecimal("66.67"));
        assertThat(second.total()).isEqualTo(new BigDecimal("33.33"));
        assertThat(first.total().add(second.total())).isEqualTo(NET);
    }

    /** Builds the return of one quantity of the line, with the quantities and refunds of the earlier returns. */
    private static ReturnTotals refund(String returned, String returnable, String quantity,
                                       Map<Long, BigDecimal> refundedBefore) {
        return ReturnCalculator.calculate(true, List.of(sourceLine(NET, returned, returnable)),
                List.of(new ReturnLineRequest(LINE_ID, new BigDecimal(quantity))), refundedBefore);
    }

    /** The line as it was sold: 3 units at 40.00, 10 percent line discount, then the sale discount of 8.00 on it. */
    private static PricedLine soldLine() {
        return new PricedLine(10L, "SKU-1", "Product 1", new BigDecimal("3"), new BigDecimal("40.00"), null,
                "ISV15", new BigDecimal("15"), null, false,
                new Discount(DiscountType.PERCENTAGE, new BigDecimal("10")), new BigDecimal("40.00"), false,
                List.of());
    }

    private static ReturnSourceLine sourceLine(BigDecimal total, String returned, String returnable) {
        return new ReturnSourceLine(LINE_ID, 10L, "SKU-1", "Product 1", new BigDecimal("3"),
                new BigDecimal(returned), new BigDecimal(returnable), total, new BigDecimal("40.00"), null,
                "ISV15", new BigDecimal("15"), new BigDecimal("40.00"), null, false, false, List.of(), List.of(),
                "NONE");
    }
}
