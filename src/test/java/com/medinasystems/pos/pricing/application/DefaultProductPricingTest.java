package com.medinasystems.pos.pricing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.pricing.PriceQuote;
import com.medinasystems.pos.pricing.domain.PriceSource;

/**
 * Covers UT-02 (price resolution, lookup order: customer list, branch list, base price) of the stage 2 test plan
 * in docs/plan.md, section "Etapa 2: pruebas".
 */
class DefaultProductPricingTest {

    private static final long PRODUCT_ID = 42L;
    private static final long BRANCH_ID = 3L;
    private static final long CUSTOMER_LIST_ID = 7L;
    private static final long BRANCH_LIST_ID = 9L;
    private static final BigDecimal QUANTITY = BigDecimal.ONE;
    private static final LocalDate DATE = LocalDate.of(2026, 12, 12);

    private final PriceService prices = mock(PriceService.class);
    private final DefaultProductPricing pricing = new DefaultProductPricing(prices);

    @Test
    @DisplayName("Returns the customer list price without asking the branch rules")
    void returnsCustomerListPriceWithoutBranchLookup() {
        when(prices.resolve(PRODUCT_ID, CUSTOMER_LIST_ID, BRANCH_ID, QUANTITY, DATE))
                .thenReturn(view(CUSTOMER_LIST_ID, PriceSource.PRICE_LIST, "99.00"));

        PriceQuote quote = pricing.quote(PRODUCT_ID, QUANTITY, BRANCH_ID, CUSTOMER_LIST_ID, DATE);

        assertThat(quote.unitPrice()).isEqualTo(new BigDecimal("99.00"));
        assertThat(quote.priceListId()).isEqualTo(CUSTOMER_LIST_ID);
        verify(prices).resolve(PRODUCT_ID, CUSTOMER_LIST_ID, BRANCH_ID, QUANTITY, DATE);
        verify(prices, never()).resolve(PRODUCT_ID, null, BRANCH_ID, QUANTITY, DATE);
    }

    @Test
    @DisplayName("Falls back to the branch rules when the customer list gives only the base price")
    void fallsBackToBranchWhenCustomerListGivesBasePrice() {
        when(prices.resolve(PRODUCT_ID, CUSTOMER_LIST_ID, BRANCH_ID, QUANTITY, DATE))
                .thenReturn(view(null, PriceSource.BASE_PRICE, "115.00"));
        when(prices.resolve(PRODUCT_ID, null, BRANCH_ID, QUANTITY, DATE))
                .thenReturn(view(BRANCH_LIST_ID, PriceSource.PRICE_LIST, "105.00"));

        PriceQuote quote = pricing.quote(PRODUCT_ID, QUANTITY, BRANCH_ID, CUSTOMER_LIST_ID, DATE);

        assertThat(quote.unitPrice()).isEqualTo(new BigDecimal("105.00"));
        assertThat(quote.priceListId()).isEqualTo(BRANCH_LIST_ID);
        verify(prices).resolve(PRODUCT_ID, CUSTOMER_LIST_ID, BRANCH_ID, QUANTITY, DATE);
        verify(prices).resolve(PRODUCT_ID, null, BRANCH_ID, QUANTITY, DATE);
    }

    @Test
    @DisplayName("Resolves only the branch rules when the customer has no price list")
    void resolvesBranchOnlyWhenCustomerHasNoList() {
        when(prices.resolve(PRODUCT_ID, null, BRANCH_ID, QUANTITY, DATE))
                .thenReturn(view(BRANCH_LIST_ID, PriceSource.PRICE_LIST, "105.00"));

        PriceQuote quote = pricing.quote(PRODUCT_ID, QUANTITY, BRANCH_ID, null, DATE);

        assertThat(quote.unitPrice()).isEqualTo(new BigDecimal("105.00"));
        assertThat(quote.priceListId()).isEqualTo(BRANCH_LIST_ID);
        verify(prices).resolve(PRODUCT_ID, null, BRANCH_ID, QUANTITY, DATE);
        verifyNoMoreInteractions(prices);
    }

    private static ProductPriceView view(Long priceListId, PriceSource source, String unitPrice) {
        return new ProductPriceView(PRODUCT_ID, priceListId, source, QUANTITY, new BigDecimal(unitPrice),
                "ISV15", new BigDecimal("15.00"), null, null, DATE);
    }
}
