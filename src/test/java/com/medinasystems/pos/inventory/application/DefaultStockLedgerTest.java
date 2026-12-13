package com.medinasystems.pos.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.AuditorAware;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.catalog.SaleableProduct;
import com.medinasystems.pos.catalog.SaleableProducts;
import com.medinasystems.pos.inventory.StockMovement;
import com.medinasystems.pos.inventory.StockMovementType;
import com.medinasystems.pos.inventory.StockReferenceType;
import com.medinasystems.pos.inventory.domain.InventoryItem;
import com.medinasystems.pos.inventory.domain.InventoryMovement;
import com.medinasystems.pos.inventory.domain.ProductSerial;
import com.medinasystems.pos.inventory.infrastructure.InventoryItemRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryMovementRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryMovementSerialRepository;
import com.medinasystems.pos.inventory.infrastructure.ProductSerialRepository;
import com.medinasystems.pos.organization.BranchInfo;
import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class DefaultStockLedgerTest {

    private static final long PRODUCT_ID = 100L;
    private static final long BRANCH_ID = 1L;
    private static final long OTHER_BRANCH_ID = 2L;
    private static final long USER_ID = 7L;
    private static final long REFERENCE_ID = 55L;
    private static final long MOVEMENT_ID = 900L;
    private static final Instant NOW = Instant.parse("2026-12-12T18:00:00Z");

    @Mock
    private InventoryItemRepository items;
    @Mock
    private InventoryMovementRepository movements;
    @Mock
    private ProductSerialRepository serialUnits;
    @Mock
    private InventoryMovementSerialRepository serialLinks;
    @Mock
    private SaleableProducts products;
    @Mock
    private InventoryBranches branches;
    @Mock
    private AuditorAware<String> auditor;

    private DefaultStockLedger ledger;

    @BeforeEach
    void setUp() {
        ledger = new DefaultStockLedger(items, movements, serialUnits, serialLinks, products, branches, auditor,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Rejects an exit that leaves a negative balance when the branch does not allow negative stock")
    void exitBelowZeroIsRejectedWhenNegativeStockIsNotAllowed() {
        stubBranch(false);
        stubProduct("NONE");
        InventoryItem item = mock(InventoryItem.class);
        when(item.getQuantity()).thenReturn(new BigDecimal("3.000"));
        when(items.findForUpdate(PRODUCT_ID, BRANCH_ID)).thenReturn(Optional.of(item));

        assertThatThrownBy(() -> exit(new BigDecimal("-5")))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("INSUFFICIENT_STOCK");
                    assertThat(e.getArguments()).containsExactly("SKU-1", "Milk 1 L", "3");
                });
        verify(movements, never()).save(any());
    }

    @Test
    @DisplayName("Allows an exit that leaves a negative balance when the branch allows negative stock")
    void exitBelowZeroIsAllowedWhenNegativeStockIsAllowed() {
        stubBranch(true);
        stubProduct("NONE");
        InventoryItem item = stubStockOf("3.000");
        stubMovementSave();

        StockMovement moved = exit(new BigDecimal("-5"));

        assertThat(moved.quantity()).isEqualByComparingTo("-5");
        assertThat(moved.resultingBalance()).isEqualByComparingTo("-2");
        verify(items).findForUpdate(PRODUCT_ID, BRANCH_ID);
        verify(item).getAverageCost();
    }

    @Test
    @DisplayName("Allows an exit that empties the stock exactly, even when negative stock is not allowed")
    void exitToExactlyZeroIsAllowedWhenNegativeStockIsNotAllowed() {
        stubBranch(false);
        stubProduct("NONE");
        stubStockOf("3.000");
        stubMovementSave();

        StockMovement moved = exit(new BigDecimal("-3"));

        assertThat(moved.resultingBalance()).isEqualByComparingTo("0");
    }

    @ParameterizedTest(name = "unit {0} cannot leave the branch")
    @ValueSource(strings = {"missing", "other-branch", "sold", "in-transit"})
    @DisplayName("Rejects an exit of a serial unit that is not available in the branch")
    void exitOfUnitNotAvailableInBranchIsRejected(String situation) {
        stubBranch(false);
        stubProduct("LIST");
        when(items.findForUpdate(PRODUCT_ID, BRANCH_ID)).thenReturn(Optional.of(mock(InventoryItem.class)));
        ProductSerial unit = unitFor(situation);
        when(serialUnits.findForUpdate(eq(PRODUCT_ID), anyCollection()))
                .thenReturn(unit == null ? List.of() : List.of(unit));

        assertThatThrownBy(() -> ledger.apply(BRANCH_ID, PRODUCT_ID, StockMovementType.EXIT, new BigDecimal("-1"),
                null, List.of("SN-1"), StockReferenceType.SALE, REFERENCE_ID, USER_ID))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("SERIAL_NOT_AVAILABLE");
                    assertThat(e.getArguments()).containsExactly("SN-1");
                });
        verify(movements, never()).save(any());
    }

    private StockMovement exit(BigDecimal signedQuantity) {
        return ledger.apply(BRANCH_ID, PRODUCT_ID, StockMovementType.EXIT, signedQuantity, null, List.of(),
                StockReferenceType.SALE, REFERENCE_ID, USER_ID);
    }

    private void stubBranch(boolean allowNegativeStock) {
        when(branches.operated(BRANCH_ID)).thenReturn(
                new BranchInfo(BRANCH_ID, "Store 1", "Main street", false, "S1", allowNegativeStock));
    }

    private void stubProduct(String serialMode) {
        when(products.find(PRODUCT_ID)).thenReturn(Optional.of(new SaleableProduct(PRODUCT_ID, "SKU-1", "Milk 1 L",
                true, false, new BigDecimal("10.0000"), "GOOD", true, serialMode, 7L, BigDecimal.ZERO, true)));
    }

    /** A stock row with the given balance and an average cost of 4.0000, as the ledger reads them. */
    private InventoryItem stubStockOf(String quantity) {
        InventoryItem item = mock(InventoryItem.class);
        when(item.getQuantity()).thenReturn(new BigDecimal(quantity));
        when(item.getAverageCost()).thenReturn(new BigDecimal("4.0000"));
        when(items.findForUpdate(PRODUCT_ID, BRANCH_ID)).thenReturn(Optional.of(item));
        return item;
    }

    private void stubMovementSave() {
        when(movements.save(any(InventoryMovement.class))).thenAnswer(invocation -> {
            InventoryMovement saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", MOVEMENT_ID);
            return saved;
        });
    }

    private static ProductSerial unitFor(String situation) {
        return switch (situation) {
            case "missing" -> null;
            case "other-branch" -> new ProductSerial(PRODUCT_ID, 7L, "SN-1", OTHER_BRANCH_ID, NOW);
            case "sold" -> {
                ProductSerial unit = new ProductSerial(PRODUCT_ID, 7L, "SN-1", BRANCH_ID, NOW);
                unit.sell(800L, NOW);
                yield unit;
            }
            case "in-transit" -> {
                ProductSerial unit = new ProductSerial(PRODUCT_ID, 7L, "SN-1", BRANCH_ID, NOW);
                unit.dispatch();
                yield unit;
            }
            default -> throw new IllegalArgumentException(situation);
        };
    }
}
