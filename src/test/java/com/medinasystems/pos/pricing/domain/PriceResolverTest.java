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
 * Covers UT-02 (price resolution) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class PriceResolverTest {

    private static final long LIST_ID = 42L;
    private static final long PRODUCT_ID = 7L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    private static final BigDecimal BASE_PRICE = new BigDecimal("115.00");
    private static final BigDecimal ONE = BigDecimal.ONE;

    @Test
    @DisplayName("Uses the fixed price of the list item for the quantity when the list is valid today")
    void fixedPriceListUsesItemPrice() {
        PriceList list = fixedPriceList(null, null);

        PriceResolution resolution = PriceResolver.resolve(list, itemAt("1", "99.00"), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal("99.00"));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
        assertThat(resolution.priceListId()).isEqualTo(LIST_ID);
    }

    @Test
    @DisplayName("Uses the base price when the valid fixed price list has no item for the product")
    void fixedPriceListWithoutItemUsesBasePrice() {
        PriceList list = fixedPriceList(null, null);

        PriceResolution resolution = PriceResolver.resolve(list, List.of(), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(BASE_PRICE);
        assertThat(resolution.source()).isEqualTo(PriceSource.BASE_PRICE);
        assertThat(resolution.priceListId()).isNull();
    }

    @Test
    @DisplayName("Applies the percentage discount to the base price through the list")
    void percentOffListAppliesDiscountToBasePrice() {
        PriceList list = percentOffList("10", null, null, true);

        PriceResolution resolution = PriceResolver.resolve(list, List.of(), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal("103.50"));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
        assertThat(resolution.priceListId()).isEqualTo(LIST_ID);
    }

    @ParameterizedTest(name = "{1} at {0}% off gives {2}")
    @CsvSource({
            "15, 99.99, 84.99",
            "10, 115.00, 103.50"
    })
    @DisplayName("Rounds the discounted price HALF_UP to two decimals")
    void percentOffRoundsHalfUp(String percent, String basePrice, String expected) {
        PriceList list = percentOffList(percent, null, null, true);

        PriceResolution resolution = PriceResolver.resolve(list, List.of(), new BigDecimal(basePrice), ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal(expected));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
    }

    @Test
    @DisplayName("Keeps the base price through a 0 percent list, but still reports the list")
    void zeroPercentListKeepsBasePrice() {
        PriceList list = percentOffList("0", null, null, true);

        PriceResolution resolution = PriceResolver.resolve(list, List.of(), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal("115.00"));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
        assertThat(resolution.priceListId()).isEqualTo(LIST_ID);
    }

    @Test
    @DisplayName("Uses the base price when there is no price list")
    void noListUsesBasePrice() {
        PriceResolution resolution = PriceResolver.resolve(null, List.of(), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(BASE_PRICE);
        assertThat(resolution.source()).isEqualTo(PriceSource.BASE_PRICE);
        assertThat(resolution.priceListId()).isNull();
    }

    @Test
    @DisplayName("Uses the base price when the price list is inactive")
    void inactiveListUsesBasePrice() {
        PriceList list = new PriceList("RETAIL", "Retail", 1L, PricingMethod.FIXED_PRICE, null, null, null,
                (short) 1, false);
        ReflectionTestUtils.setField(list, "id", LIST_ID);

        PriceResolution resolution = PriceResolver.resolve(list, itemAt("1", "99.00"), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(BASE_PRICE);
        assertThat(resolution.source()).isEqualTo(PriceSource.BASE_PRICE);
        assertThat(resolution.priceListId()).isNull();
    }

    @Test
    @DisplayName("Uses the base price when the list validity ended the day before")
    void expiredListUsesBasePrice() {
        PriceList list = fixedPriceList(null, LocalDate.of(2026, 12, 11));

        PriceResolution resolution = PriceResolver.resolve(list, itemAt("1", "99.00"), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(BASE_PRICE);
        assertThat(resolution.source()).isEqualTo(PriceSource.BASE_PRICE);
        assertThat(resolution.priceListId()).isNull();
    }

    @Test
    @DisplayName("Uses the base price when the list validity starts the day after")
    void notStartedListUsesBasePrice() {
        PriceList list = fixedPriceList(LocalDate.of(2026, 12, 13), null);

        PriceResolution resolution = PriceResolver.resolve(list, itemAt("1", "99.00"), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(BASE_PRICE);
        assertThat(resolution.source()).isEqualTo(PriceSource.BASE_PRICE);
        assertThat(resolution.priceListId()).isNull();
    }

    @Test
    @DisplayName("Includes the start and end dates of the validity in the range")
    void validityBoundsAreInclusive() {
        PriceList list = fixedPriceList(TODAY, TODAY);

        PriceResolution resolution = PriceResolver.resolve(list, itemAt("1", "99.00"), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal("99.00"));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
        assertThat(resolution.priceListId()).isEqualTo(LIST_ID);
    }

    @Test
    @DisplayName("Treats missing validity bounds as no limit on that side")
    void openBoundsAreNotLimited() {
        PriceList list = fixedPriceList(null, null);

        PriceResolution resolution = PriceResolver.resolve(list, itemAt("1", "99.00"), BASE_PRICE, ONE, TODAY);

        assertThat(resolution.unitPrice()).isEqualTo(new BigDecimal("99.00"));
        assertThat(resolution.source()).isEqualTo(PriceSource.PRICE_LIST);
        assertThat(resolution.priceListId()).isEqualTo(LIST_ID);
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

    private static List<PriceListItem> itemAt(String minQuantity, String price) {
        return List.of(new PriceListItem(LIST_ID, PRODUCT_ID, new BigDecimal(minQuantity), new BigDecimal(price)));
    }
}
