package com.medinasystems.pos.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Covers UT-01 (ISV backward calculation) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class TaxBreakdownTest {

    @ParameterizedTest(name = "price {0} at {1}% gives base {2} and tax {3}")
    @CsvSource({
            "115.00, 15, 100.00, 15.00",
            "118.00, 18, 100.00, 18.00"
    })
    @DisplayName("Splits a price with tax into its taxable base and tax")
    void splitsPriceWithTaxIntoBaseAndTax(String price, String rate, String base, String tax) {
        TaxBreakdown breakdown = TaxBreakdown.of(new BigDecimal(price), new BigDecimal(rate));

        assertThat(breakdown.taxableBase()).isEqualTo(new BigDecimal(base));
        assertThat(breakdown.taxAmount()).isEqualTo(new BigDecimal(tax));
    }

    @ParameterizedTest(name = "price {0} at {1}% rounds base to {2} and tax to {3}")
    @CsvSource({
            "10.00, 15, 8.70, 1.30",
            "1.00, 15, 0.87, 0.13",
            "0.01, 15, 0.01, 0.00"
    })
    @DisplayName("Rounds the base HALF_UP to two decimals and derives the tax from it")
    void roundsBaseHalfUpToTwoDecimals(String price, String rate, String base, String tax) {
        TaxBreakdown breakdown = TaxBreakdown.of(new BigDecimal(price), new BigDecimal(rate));

        assertThat(breakdown.taxableBase()).isEqualTo(new BigDecimal(base));
        assertThat(breakdown.taxAmount()).isEqualTo(new BigDecimal(tax));
    }

    @ParameterizedTest(name = "price {0} at rate 0 keeps the price as base")
    @CsvSource({"0.01", "9.99", "1234.56"})
    @DisplayName("Keeps the whole price as base and gives zero tax when the rate is 0")
    void zeroRateKeepsPriceAsBaseWithNoTax(String price) {
        BigDecimal amount = new BigDecimal(price);

        TaxBreakdown breakdown = TaxBreakdown.of(amount, BigDecimal.ZERO);

        assertThat(breakdown.taxableBase()).isEqualTo(amount);
        assertThat(breakdown.taxAmount()).isEqualTo(new BigDecimal("0.00"));
    }

    @ParameterizedTest(name = "price {0} at {1}% has base and tax with scale 2")
    @CsvSource({
            "0.01, 15",
            "9.99, 15",
            "115.00, 15",
            "1234.56, 15",
            "99999.99, 15",
            "0.01, 18",
            "9.99, 18",
            "115.00, 18",
            "1234.56, 18",
            "99999.99, 18"
    })
    @DisplayName("Always returns the base and the tax with exactly two decimals")
    void baseAndTaxHaveExactlyTwoDecimals(String price, String rate) {
        TaxBreakdown breakdown = TaxBreakdown.of(new BigDecimal(price), new BigDecimal(rate));

        assertThat(breakdown.taxableBase().scale()).isEqualTo(2);
        assertThat(breakdown.taxAmount().scale()).isEqualTo(2);
    }

    @ParameterizedTest(name = "price {0} at {1}% adds base and tax back to the price")
    @CsvSource({
            "0.01, 15",
            "9.99, 15",
            "115.00, 15",
            "1234.56, 15",
            "99999.99, 15",
            "0.01, 18",
            "9.99, 18",
            "115.00, 18",
            "1234.56, 18",
            "99999.99, 18"
    })
    @DisplayName("Makes the base plus the tax equal to the price exactly")
    void baseAndTaxAddUpToThePriceExactly(String price, String rate) {
        BigDecimal amount = new BigDecimal(price);

        TaxBreakdown breakdown = TaxBreakdown.of(amount, new BigDecimal(rate));

        assertThat(breakdown.taxableBase().add(breakdown.taxAmount())).isEqualTo(amount);
    }

    @Test
    @DisplayName("Rejects a null price")
    void rejectsNullPrice() {
        assertThatNullPointerException()
                .isThrownBy(() -> TaxBreakdown.of(null, new BigDecimal("15")));
    }

    @Test
    @DisplayName("Rejects a null rate")
    void rejectsNullRate() {
        assertThatNullPointerException()
                .isThrownBy(() -> TaxBreakdown.of(new BigDecimal("115.00"), null));
    }
}
