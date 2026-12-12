package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Covers UT-01 (ISV backward calculation) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class TaxSplitTest {

    @ParameterizedTest(name = "amount {0} at {1}% gives base {2} and tax {3}")
    @CsvSource({
            "115.00, 15, 100.00, 15.00",
            "118.00, 18, 100.00, 18.00",
            "100.00, 0, 100.00, 0.00"
    })
    @DisplayName("Splits an amount with tax into its taxable base and tax")
    void splitsAmountWithTaxIntoBaseAndTax(String amount, String rate, String base, String tax) {
        TaxSplit split = TaxSplit.of(new BigDecimal(amount), new BigDecimal(rate));

        assertThat(split.taxableBase()).isEqualTo(new BigDecimal(base));
        assertThat(split.taxAmount()).isEqualTo(new BigDecimal(tax));
    }

    @ParameterizedTest(name = "amount {0} at {1}% rounds base to {2} and tax to {3}")
    @CsvSource({
            "10.00, 15, 8.70, 1.30",
            "1.00, 15, 0.87, 0.13",
            "0.01, 15, 0.01, 0.00"
    })
    @DisplayName("Rounds the base HALF_UP to two decimals and derives the tax from it")
    void roundsBaseHalfUpToTwoDecimals(String amount, String rate, String base, String tax) {
        TaxSplit split = TaxSplit.of(new BigDecimal(amount), new BigDecimal(rate));

        assertThat(split.taxableBase()).isEqualTo(new BigDecimal(base));
        assertThat(split.taxAmount()).isEqualTo(new BigDecimal(tax));
    }

    @ParameterizedTest(name = "amount {0} at {1}% has base and tax with scale 2")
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
    void baseAndTaxHaveExactlyTwoDecimals(String amount, String rate) {
        TaxSplit split = TaxSplit.of(new BigDecimal(amount), new BigDecimal(rate));

        assertThat(split.taxableBase().scale()).isEqualTo(2);
        assertThat(split.taxAmount().scale()).isEqualTo(2);
    }

    @ParameterizedTest(name = "amount {0} at {1}% adds base and tax back to the amount")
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
    @DisplayName("Makes the base plus the tax equal to the amount exactly")
    void baseAndTaxAddUpToTheAmountExactly(String amount, String rate) {
        BigDecimal value = new BigDecimal(amount);

        TaxSplit split = TaxSplit.of(value, new BigDecimal(rate));

        assertThat(split.taxableBase().add(split.taxAmount())).isEqualTo(value);
    }
}
