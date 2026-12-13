package com.medinasystems.pos.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.medinasystems.pos.catalog.SaleableProduct;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class InventoryItemTest {

    private static final long PRODUCT_ID = 100L;
    private static final Instant MOVED_AT = Instant.parse("2026-12-12T18:00:00Z");

    @Test
    @DisplayName("A movement stores the new quantity and average cost, and copies the product data")
    void applyMovementStoresStockAndProductCopies() {
        InventoryItem item = new InventoryItem();

        item.applyMovement(new BigDecimal("12.500"), new BigDecimal("10.2500"), product("SKU-1", "Milk 1 L", 7L,
                new BigDecimal("5")), MOVED_AT);

        assertThat(item.getQuantity()).isEqualTo(new BigDecimal("12.500"));
        assertThat(item.getAverageCost()).isEqualTo(new BigDecimal("10.2500"));
        assertThat(item.getProductSku()).isEqualTo("SKU-1");
        assertThat(item.getProductName()).isEqualTo("Milk 1 L");
        assertThat(item.getCategoryId()).isEqualTo(7L);
        assertThat(item.getMinStock()).isEqualTo(new BigDecimal("5"));
        assertThat(item.getLastMovementAt()).isEqualTo(MOVED_AT);
    }

    @Test
    @DisplayName("A later movement refreshes the product copies from the catalog, including a missing category")
    void applyMovementRefreshesProductCopies() {
        InventoryItem item = new InventoryItem();
        item.applyMovement(new BigDecimal("3"), new BigDecimal("2.0000"), product("SKU-1", "Milk 1 L", 7L,
                new BigDecimal("5")), MOVED_AT);

        item.applyMovement(new BigDecimal("1"), new BigDecimal("2.0000"), product("SKU-2", "Milk 2 L", null,
                BigDecimal.ZERO), MOVED_AT);

        assertThat(item.getProductSku()).isEqualTo("SKU-2");
        assertThat(item.getProductName()).isEqualTo("Milk 2 L");
        assertThat(item.getCategoryId()).isNull();
        assertThat(item.getMinStock()).isEqualTo(BigDecimal.ZERO);
    }

    @ParameterizedTest(name = "quantity {0} with minimum {1} is below minimum: {2}")
    @CsvSource({
            "4, 5, true",
            "-1, 5, true",
            "4.999, 5.000, true",
            "5, 5, false",
            "5.000, 5, false",
            "6, 5, false",
            "-3, 0, false"
    })
    @DisplayName("Is below minimum only when the minimum is set and the stock is under it")
    void isBelowMinimumFollowsMinimum(String quantity, String minStock, boolean expected) {
        InventoryItem item = new InventoryItem();
        item.applyMovement(new BigDecimal(quantity), new BigDecimal("1.0000"), product("SKU-1", "Milk 1 L", 7L,
                new BigDecimal(minStock)), MOVED_AT);

        assertThat(item.isBelowMinimum()).isEqualTo(expected);
    }

    @Test
    @DisplayName("A zero minimum never raises the alert, even with zero stock")
    void zeroMinimumNeverBelowMinimum() {
        InventoryItem item = new InventoryItem();
        item.applyMovement(BigDecimal.ZERO, new BigDecimal("1.0000"), product("SKU-1", "Milk 1 L", 7L,
                BigDecimal.ZERO), MOVED_AT);

        assertThat(item.isBelowMinimum()).isFalse();
    }

    private static SaleableProduct product(String sku, String name, Long categoryId, BigDecimal minStock) {
        return new SaleableProduct(PRODUCT_ID, sku, name, true, false, new BigDecimal("10.0000"), "GOOD", true,
                "NONE", categoryId, minStock, true);
    }
}
