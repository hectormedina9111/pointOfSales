package com.medinasystems.pos.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-06 (product rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class ProductTest {

    private static final BigDecimal PRICE = new BigDecimal("115.00");
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final Tax ACTIVE_TAX = new Tax(1L, "ISV15", "ISV 15 %", new BigDecimal("15.00"), true);
    private static final Tax INACTIVE_TAX = new Tax(1L, "ISV0", "Exento", new BigDecimal("0.00"), false);
    private static final UnitOfMeasure UNIT = new UnitOfMeasure("UNIT", "Unit", false, true);
    private static final UnitOfMeasure KG = new UnitOfMeasure("KG", "Kilogram", true, true);
    private static final UnitOfMeasure INACTIVE_UNIT = new UnitOfMeasure("BOX", "Box", false, false);

    @ParameterizedTest(name = "serial mode {0} is accepted for a good with a whole unit")
    @EnumSource(SerialMode.class)
    @DisplayName("Accepts a good that tracks inventory with a whole unit for every serial mode")
    void goodWithWholeUnitAcceptsEverySerialMode(SerialMode mode) {
        Product product = new Product(valid(ProductType.GOOD, mode, true, UNIT));

        assertThat(product.getSerialMode()).isEqualTo(mode);
    }

    @Test
    @DisplayName("Accepts a good without serials sold by a unit with decimals")
    void noSerialsAcceptsDecimalUnit() {
        Product product = new Product(valid(ProductType.GOOD, SerialMode.NONE, true, KG));

        assertThat(product.getUnitOfMeasure()).isEqualTo(KG);
    }

    @ParameterizedTest(name = "serial mode {0} is rejected with a unit that has decimals")
    @EnumSource(value = SerialMode.class, names = {"MANUAL", "LIST"})
    @DisplayName("Rejects serial numbers on a unit that has decimals")
    void serialsRequireWholeUnit(SerialMode mode) {
        ProductDetails details = valid(ProductType.GOOD, mode, true, KG);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIALS_REQUIRE_WHOLE_UNIT"));
    }

    @ParameterizedTest(name = "serial mode {0} is rejected without tracking inventory")
    @EnumSource(value = SerialMode.class, names = {"MANUAL", "LIST"})
    @DisplayName("Rejects serial numbers on a product that does not track inventory")
    void serialsRequireInventory(SerialMode mode) {
        ProductDetails details = valid(ProductType.GOOD, mode, false, UNIT);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIALS_REQUIRE_INVENTORY"));
    }

    @ParameterizedTest(name = "serial mode {0} is rejected for a service")
    @EnumSource(value = SerialMode.class, names = {"MANUAL", "LIST"})
    @DisplayName("Rejects serial numbers on a service")
    void serviceWithSerialsIsRejected(SerialMode mode) {
        ProductDetails details = valid(ProductType.SERVICE, mode, true, UNIT);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERVICE_WITH_SERIALS"));
    }

    @Test
    @DisplayName("Accepts a service without serials and forces its inventory tracking off")
    void serviceWithoutSerialsForcesNoInventory() {
        Product product = new Product(valid(ProductType.SERVICE, SerialMode.NONE, true, UNIT));

        assertThat(product.getProductType()).isEqualTo(ProductType.SERVICE);
        assertThat(product.isTracksInventory()).isFalse();
    }

    @Test
    @DisplayName("Rejects a negative minimum stock")
    void negativeMinStockIsRejected() {
        ProductDetails details = new ProductDetails("SKU-001", null, "Test product", null, null,
                ACTIVE_TAX, UNIT, PRICE, null, ProductType.GOOD, true, SerialMode.NONE, false,
                new BigDecimal("-1.000"), null, true);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NEGATIVE_QUANTITY"));
    }

    @Test
    @DisplayName("Rejects a negative sale price")
    void negativeSalePriceIsRejected() {
        ProductDetails details = new ProductDetails("SKU-001", null, "Test product", null, null,
                ACTIVE_TAX, UNIT, new BigDecimal("-1.00"), null, ProductType.GOOD, true, SerialMode.NONE,
                false, ZERO, null, true);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NEGATIVE_AMOUNT"));
    }

    @Test
    @DisplayName("Rejects a negative cost")
    void negativeCostIsRejected() {
        ProductDetails details = new ProductDetails("SKU-001", null, "Test product", null, null,
                ACTIVE_TAX, UNIT, PRICE, new BigDecimal("-0.01"), ProductType.GOOD, true, SerialMode.NONE,
                false, ZERO, null, true);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NEGATIVE_AMOUNT"));
    }

    @Test
    @DisplayName("Rejects a product whose tax is inactive")
    void inactiveTaxIsRejected() {
        ProductDetails details = new ProductDetails("SKU-001", null, "Test product", null, null,
                INACTIVE_TAX, UNIT, PRICE, null, ProductType.GOOD, true, SerialMode.NONE, false,
                ZERO, null, true);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TAX_INACTIVE"));
    }

    @Test
    @DisplayName("Rejects a product whose unit of measure is inactive")
    void inactiveUnitIsRejected() {
        ProductDetails details = valid(ProductType.GOOD, SerialMode.NONE, true, INACTIVE_UNIT);

        assertThatThrownBy(() -> new Product(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("UNIT_INACTIVE"));
    }

    @Test
    @DisplayName("Rejects an update that switches to an inactive tax and keeps the previous tax")
    void updateWithInactiveTaxIsRejected() {
        Product product = new Product(valid(ProductType.GOOD, SerialMode.NONE, true, UNIT));
        ProductDetails details = new ProductDetails("SKU-001", null, "Test product", null, null,
                INACTIVE_TAX, UNIT, PRICE, null, ProductType.GOOD, true, SerialMode.NONE, false,
                ZERO, null, true);

        assertThatThrownBy(() -> product.update(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TAX_INACTIVE"));
        assertThat(product.getTax()).isSameAs(ACTIVE_TAX);
    }

    @Test
    @DisplayName("Rejects an update that enables serials without inventory tracking")
    void updateWithSerialsRequiresInventory() {
        Product product = new Product(valid(ProductType.GOOD, SerialMode.NONE, true, UNIT));
        ProductDetails details = valid(ProductType.GOOD, SerialMode.LIST, false, UNIT);

        assertThatThrownBy(() -> product.update(details))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIALS_REQUIRE_INVENTORY"));
        assertThat(product.getSerialMode()).isEqualTo(SerialMode.NONE);
    }

    /** A product with active tax, the given type, serial mode, inventory flag and unit. */
    private static ProductDetails valid(ProductType type, SerialMode mode, boolean tracksInventory,
            UnitOfMeasure unit) {
        return new ProductDetails("SKU-001", null, "Test product", null, null, ACTIVE_TAX, unit,
                PRICE, null, type, tracksInventory, mode, false, ZERO, null, true);
    }
}
