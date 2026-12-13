package com.medinasystems.pos.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.AuditorAware;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.catalog.SaleableProduct;
import com.medinasystems.pos.catalog.SaleableProducts;
import com.medinasystems.pos.inventory.StockLedger;
import com.medinasystems.pos.inventory.domain.InventoryDocument;
import com.medinasystems.pos.inventory.domain.InventoryDocumentCounter;
import com.medinasystems.pos.inventory.domain.InventoryDocumentType;
import com.medinasystems.pos.inventory.infrastructure.InventoryDocumentCounterRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryDocumentRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryItemRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryTransferRepository;
import com.medinasystems.pos.inventory.infrastructure.ProductSerialRepository;
import com.medinasystems.pos.organization.BranchDirectory;
import com.medinasystems.pos.organization.BranchInfo;
import com.medinasystems.pos.security.UserDirectory;
import com.medinasystems.pos.shared.BranchScope;
import com.medinasystems.pos.shared.BusinessRuleException;
import com.medinasystems.pos.shared.NodeProperties;
import com.medinasystems.pos.shared.NodeRole;
import com.medinasystems.pos.sync.Outbox;

/**
 * Covers UT-19 (transfer and serial status rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 *
 * <p>The signed-in user comes from the security context, so {@link CurrentUser} is mocked for the whole class.
 */
@ExtendWith(MockitoExtension.class)
class InventoryDocumentServiceTest {

    private static final long USER_ID = 10L;
    private static final long BRANCH_ID = 1L;
    private static final long PRODUCT_ID = 100L;
    private static final long DOCUMENT_ID = 300L;
    private static final Instant NOW = Instant.parse("2026-12-12T18:00:00Z");

    @Mock
    private InventoryDocumentRepository documents;
    @Mock
    private InventoryDocumentCounterRepository counters;
    @Mock
    private InventoryItemRepository items;
    @Mock
    private StockLedger ledger;
    @Mock
    private InventoryBranches branches;
    @Mock
    private BranchScope scope;
    @Mock
    private BranchDirectory branchDirectory;
    @Mock
    private UserDirectory users;
    @Mock
    private SaleableProducts products;
    @Mock
    private Outbox outbox;
    @Mock
    private SerialTrail serialTrail;
    @Mock
    private ApplicationEventPublisher events;
    @Mock
    private AuditorAware<String> auditor;
    @Mock
    private InventoryTransferRepository transfers;
    @Mock
    private ProductSerialRepository serialUnits;
    @Mock
    private EquipmentRules equipmentRules;

    private InventoryDocumentService service;
    private MockedStatic<CurrentUser> currentUser;

    @BeforeEach
    void setUp() {
        currentUser = mockStatic(CurrentUser.class);
        currentUser.when(CurrentUser::id).thenReturn(USER_ID);
        service = new InventoryDocumentService(documents, counters, items, ledger, branches, scope,
                new NodeProperties(NodeRole.CENTRAL, 0, null), branchDirectory, users, products, outbox, serialTrail,
                events, auditor, Clock.fixed(NOW, ZoneOffset.UTC), transfers, serialUnits, equipmentRules);
    }

    @AfterEach
    void tearDown() {
        currentUser.close();
    }

    @ParameterizedTest(name = "reason {0} is rejected for an exit")
    @NullSource
    @ValueSource(strings = {"   "})
    @DisplayName("Rejects an exit without a reason")
    void exitWithoutReasonIsRejected(String reason) {
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.EXIT, BRANCH_ID, reason, null,
                "doc-1", List.of(line(PRODUCT_ID, "1", null, null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVENTORY_REASON_REQUIRED"));
    }

    @ParameterizedTest(name = "quantity {0} is rejected for an entry")
    @ValueSource(strings = {"0", "-2"})
    @DisplayName("Rejects an entry line whose quantity is not above zero")
    void entryQuantityNotAboveZeroIsRejected(String quantity) {
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ENTRY, BRANCH_ID, null, null,
                "doc-2", List.of(line(PRODUCT_ID, quantity, null, null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
    }

    @Test
    @DisplayName("Rejects an entry line without quantity")
    void entryWithoutQuantityIsRejected() {
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ENTRY, BRANCH_ID, null, null,
                "doc-3", List.of(line(PRODUCT_ID, null, null, null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
    }

    @Test
    @DisplayName("Rejects an entry line with a negative unit cost")
    void negativeUnitCostIsRejected() {
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ENTRY, BRANCH_ID, null, null,
                "doc-4", List.of(line(PRODUCT_ID, "1", null, "-0.01")));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NEGATIVE_AMOUNT"));
    }

    @ParameterizedTest(name = "counted quantity {0} is rejected for an adjustment")
    @NullSource
    @ValueSource(strings = {"-1"})
    @DisplayName("Rejects an adjustment line whose counted quantity is missing or negative")
    void adjustmentCountedQuantityMissingOrNegativeIsRejected(String counted) {
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ADJUSTMENT, BRANCH_ID, "Count",
                null, "doc-5", List.of(line(PRODUCT_ID, null, counted, null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_COUNTED_QUANTITY"));
    }

    @Test
    @DisplayName("Rejects a document that lists the same product twice")
    void productTwiceIsRejected() {
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ENTRY, BRANCH_ID, null, null,
                "doc-6", List.of(line(PRODUCT_ID, "1", null, null), line(PRODUCT_ID, "2", null, null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_DOCUMENT_LINE"));
    }

    @Test
    @DisplayName("Rejects a general entry of a product with serial numbers: its units enter with an equipment load")
    void entryOfSerialProductIsRejected() {
        when(products.find(PRODUCT_ID)).thenReturn(Optional.of(product("LIST")));
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ENTRY, BRANCH_ID, null, null,
                "doc-7", List.of(line(PRODUCT_ID, "1", null, null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SERIAL_PRODUCT_USE_EQUIPMENT_LOAD"));
    }

    @Test
    @DisplayName("Central node rejects a document that does not name its branch")
    void centralRequiresBranch() {
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ENTRY, null, null, null,
                "doc-8", List.of(line(PRODUCT_ID, "1", null, null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVENTORY_BRANCH_REQUIRED"));
    }

    @Test
    @DisplayName("An adjustment that changes no stock is rejected and nothing is kept")
    void adjustmentWithoutChangeIsRejected() {
        when(branches.operated(BRANCH_ID)).thenReturn(
                new BranchInfo(BRANCH_ID, "Central", "Main street", false, "CEN", false));
        when(counters.findForUpdate(BRANCH_ID, "ADJUSTMENT"))
                .thenReturn(Optional.of(new InventoryDocumentCounter(BRANCH_ID, "ADJUSTMENT")));
        when(documents.save(any(InventoryDocument.class))).thenAnswer(invocation -> {
            InventoryDocument saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", DOCUMENT_ID);
            return saved;
        });
        InventoryDocumentData data = new InventoryDocumentData(InventoryDocumentType.ADJUSTMENT, BRANCH_ID, "Count",
                null, "doc-9", List.of(line(PRODUCT_ID, null, "5", null)));

        assertThatThrownBy(() -> service.post(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("ADJUSTMENT_WITHOUT_CHANGE"));
    }

    private static InventoryDocumentData.LineData line(long productId, String quantity, String counted,
                                                       String unitCost) {
        return new InventoryDocumentData.LineData(productId, amount(quantity), amount(counted), amount(unitCost),
                List.of());
    }

    private static BigDecimal amount(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private static SaleableProduct product(String serialMode) {
        return new SaleableProduct(PRODUCT_ID, "SKU-1", "Milk 1 L", true, false, new BigDecimal("10.0000"), "GOOD",
                true, serialMode, 7L, BigDecimal.ZERO, true);
    }
}
