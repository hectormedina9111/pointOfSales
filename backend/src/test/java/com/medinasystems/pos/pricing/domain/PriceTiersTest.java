package com.medinasystems.pos.pricing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Covers UT-03 (quantity tiers) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class PriceTiersTest {

    private static final long LIST_ID = 42L;
    private static final long PRODUCT_ID = 7L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final BigDecimal BASE_PRICE = new BigDecimal("30.00");

    @ParameterizedTest(name = "quantity {0} gives {1}")
    @CsvSource({
            "1, 25.00",
            "11, 25.00",
            "11.999, 25.00",
            "12, 22.00",
            "12.001, 22.00",
            "99.999, 22.00",
            "100, 20.00",
            "250, 20.00"
    })
    @DisplayName("Picks the highest tier that does not exceed the quantity, regardless of item order")
    void quantityTiersPickHighestTierNotExceedingQuantity(String quantity, String expected) {
        PriceList list = fixedPriceList(null, null);

        PriceResolution resolution = PriceResolver.resolve(list, unsortedTiers(), BASE_PRICE,
                new BigDecimal(quantity), TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal(expected));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
        assertThat(resolution.priceListId()).isEqualTo(LIST_ID);
    }

    @Test
    @DisplayName("Uses the base price when the smallest tier starts above the quantity")
    void smallestTierAboveQuantityUsesBasePrice() {
        PriceList list = fixedPriceList(null, null);
        List<PriceListItem> items = List.of(
                new PriceListItem(LIST_ID, PRODUCT_ID, new BigDecimal("100"), new BigDecimal("20.00")),
                new PriceListItem(LIST_ID, PRODUCT_ID, new BigDecimal("12"), new BigDecimal("22.00")));

        PriceResolution resolution = PriceResolver.resolve(list, items, BASE_PRICE, new BigDecimal("5"), TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(BASE_PRICE);
        assertThat(resolution.source()).isEqualTo(PriceSource.BASE_PRICE);
        assertThat(resolution.priceListId()).isNull();
    }

    @Test
    @DisplayName("Ignores the items of a percentage list and applies the percentage to the base price")
    void percentOffListIgnoresTierItems() {
        PriceList list = percentOffList("10", null, null, true);

        PriceResolution resolution = PriceResolver.resolve(list, unsortedTiers(), BASE_PRICE,
                new BigDecimal("100"), TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal("27.00"));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
        assertThat(resolution.priceListId()).isEqualTo(LIST_ID);
    }

    private static List<PriceListItem> unsortedTiers() {
        return List.of(
                new PriceListItem(LIST_ID, PRODUCT_ID, new BigDecimal("12"), new BigDecimal("22.00")),
                new PriceListItem(LIST_ID, PRODUCT_ID, new BigDecimal("1"), new BigDecimal("25.00")),
                new PriceListItem(LIST_ID, PRODUCT_ID, new BigDecimal("100"), new BigDecimal("20.00")));
    }

    private static PriceList fixedPriceList(LocalDate validFrom, LocalDate validTo) {
        PriceList list = new PriceList("RETAIL", "Retail", 1L, PricingMethod.FIXED_PRICE, null, validFrom, validTo,
                (short) 1, true);
        ReflectionTestUtils.setField(list, "id", LIST_ID);
        return list;
    }

    private static PriceList percentOffList(String percent, LocalDate validFrom, LocalDate validTo, boolean active) {
        PriceList list = new PriceList("WHOLESALE", "Wholesale", 1L, PricingMethod.PERCENT_OFF_BASE,
                new BigDecimal(percent), validFrom, validTo, (short) 1, active);
        ReflectionTestUtils.setField(list, "id", LIST_ID);
        return list;
    }
}
