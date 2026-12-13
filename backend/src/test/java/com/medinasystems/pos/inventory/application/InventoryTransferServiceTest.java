package com.medinasystems.pos.inventory.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.AuditorAware;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.catalog.SaleableProduct;
import com.medinasystems.pos.catalog.SaleableProducts;
import com.medinasystems.pos.inventory.StockLedger;
import com.medinasystems.pos.inventory.domain.InventoryTransfer;
import com.medinasystems.pos.inventory.domain.InventoryTransferLine;
import com.medinasystems.pos.inventory.domain.TransferStatus;
import com.medinasystems.pos.inventory.infrastructure.InventoryDocumentCounterRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryDocumentRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryItemRepository;
import com.medinasystems.pos.inventory.infrastructure.InventoryTransferRepository;
import com.medinasystems.pos.inventory.infrastructure.ProductSerialRepository;
import com.medinasystems.pos.organization.BranchDirectory;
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
class InventoryTransferServiceTest {

    private static final long USER_ID = 10L;
    private static final long RECEIVER_ID = 20L;
    private static final long TRANSFER_ID = 7L;
    private static final long ORIGIN_BRANCH_ID = 1L;
    private static final long DESTINATION_BRANCH_ID = 2L;
    private static final long PRODUCT_ID = 100L;
    private static final long OTHER_PRODUCT_ID = 200L;
    private static final Instant SENT_AT = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-13T09:30:00Z");

    @Mock
    private InventoryTransferRepository transfers;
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
    private InventoryDocumentRepository documents;
    @Mock
    private Outbox outbox;
    @Mock
    private SerialTrail serialTrail;
    @Mock
    private ApplicationEventPublisher events;
    @Mock
    private AuditorAware<String> auditor;
    @Mock
    private ProductSerialRepository serialUnits;
    @Mock
    private EquipmentRules equipmentRules;

    private InventoryTransferService service;
    private MockedStatic<CurrentUser> currentUser;

    @BeforeEach
    void setUp() {
        currentUser = mockStatic(CurrentUser.class);
        currentUser.when(CurrentUser::id).thenReturn(USER_ID);
        service = new InventoryTransferService(transfers, counters, items, ledger, branches, scope,
                new NodeProperties(NodeRole.CENTRAL, 0, null), branchDirectory, users, products, documents, outbox,
                serialTrail, events, auditor, Clock.fixed(RECEIVED_AT, ZoneOffset.UTC), serialUnits, equipmentRules);
    }

    @AfterEach
    void tearDown() {
        currentUser.close();
    }

    // Send

    @Test
    @DisplayName("Rejects a transfer whose destination is the branch it leaves, and moves no stock")
    void sameBranchIsRejected() {
        TransferData data = send(ORIGIN_BRANCH_ID, ORIGIN_BRANCH_ID, "send-1", List.of(line(PRODUCT_ID, "1")));

        assertThatThrownBy(() -> service.send(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TRANSFER_SAME_BRANCH"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a transfer to a branch that is inactive or does not exist")
    void inactiveDestinationIsRejected() {
        when(branchDirectory.isActive(DESTINATION_BRANCH_ID)).thenReturn(false);
        TransferData data = send(ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, "send-2", List.of(line(PRODUCT_ID, "1")));

        assertThatThrownBy(() -> service.send(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TRANSFER_BRANCH_INACTIVE"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a transfer without lines")
    void transferWithoutLinesIsRejected() {
        when(branchDirectory.isActive(DESTINATION_BRANCH_ID)).thenReturn(true);
        TransferData data = send(ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, "send-3", List.of());

        assertThatThrownBy(() -> service.send(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TRANSFER_WITHOUT_LINES"));
        verifyNoInteractions(ledger);
    }

    @ParameterizedTest(name = "quantity {0} is rejected")
    @CsvSource({"0", "-1.5"})
    @DisplayName("Rejects a line whose quantity is not above zero")
    void quantityNotAboveZeroIsRejected(String quantity) {
        when(branchDirectory.isActive(DESTINATION_BRANCH_ID)).thenReturn(true);
        TransferData data = send(ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, "send-4",
                List.of(line(PRODUCT_ID, quantity)));

        assertThatThrownBy(() -> service.send(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a line without quantity")
    void lineWithoutQuantityIsRejected() {
        when(branchDirectory.isActive(DESTINATION_BRANCH_ID)).thenReturn(true);
        TransferData data = send(ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, "send-5",
                List.of(new TransferData.LineData(PRODUCT_ID, null, List.of())));

        assertThatThrownBy(() -> service.send(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_QUANTITY"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a transfer that lists the same product twice")
    void productTwiceIsRejected() {
        when(branchDirectory.isActive(DESTINATION_BRANCH_ID)).thenReturn(true);
        TransferData data = send(ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, "send-6",
                List.of(line(PRODUCT_ID, "1"), line(PRODUCT_ID, "2")));

        assertThatThrownBy(() -> service.send(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_DOCUMENT_LINE"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Central node rejects a transfer that does not name its origin branch")
    void centralRequiresOriginBranch() {
        TransferData data = send(null, DESTINATION_BRANCH_ID, "send-7", List.of(line(PRODUCT_ID, "1")));

        assertThatThrownBy(() -> service.send(data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVENTORY_BRANCH_REQUIRED"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("A send key already used returns the transfer it created and sends nothing")
    void repeatedSendKeyReturnsExistingTransfer() {
        InventoryTransfer existing = newTransfer("send-8");
        ReflectionTestUtils.setField(existing, "id", TRANSFER_ID);
        when(transfers.findBySendIdempotencyKey("send-8")).thenReturn(Optional.of(existing));
        TransferData data = send(ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, "send-8", List.of(line(PRODUCT_ID, "1")));

        TransferView view = service.send(data);

        assertThat(view.id()).isEqualTo(TRANSFER_ID);
        assertThat(view.number()).isEqualTo("TR-CEN-000001");
        verifyNoInteractions(ledger);
        verify(transfers, never()).save(any());
    }

    // Receive

    @Test
    @DisplayName("Rejects a receipt by a node that does not operate the destination branch")
    void receiptFromAnotherBranchIsRejected() {
        InventoryTransfer transfer = newTransfer("send-9");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-1")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TRANSFER_WRONG_BRANCH"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("A receive key already used returns the transfer it received and receives nothing")
    void repeatedReceiveKeyReturnsReceivedTransfer() {
        InventoryTransfer transfer = newTransfer("send-10");
        ReflectionTestUtils.setField(transfer, "id", TRANSFER_ID);
        transfer.receive(TransferStatus.RECEIVED, RECEIVED_AT, RECEIVER_ID, "all good", "receive-2");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);

        TransferView view = service.receive(TRANSFER_ID, receipt("receive-2"));

        assertThat(view.status()).isEqualTo(TransferStatus.RECEIVED);
        assertThat(view.id()).isEqualTo(TRANSFER_ID);
        verifyNoInteractions(ledger);
        verify(transfers, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("Rejects a receipt of a transfer that was already received under another key")
    void receivedTransferCannotBeReceivedAgain() {
        InventoryTransfer transfer = newTransfer("send-11");
        transfer.receive(TransferStatus.RECEIVED, RECEIVED_AT, RECEIVER_ID, null, "receive-3");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-4")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TRANSFER_NOT_IN_TRANSIT"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a receive key that another transfer already used")
    void receiveKeyUsedByAnotherTransferIsRejected() {
        InventoryTransfer transfer = newTransfer("send-12");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);
        when(transfers.findByReceiveIdempotencyKey("receive-5")).thenReturn(Optional.of(newTransfer("send-13")));

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-5")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_IDEMPOTENCY_KEY"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a receipt that answers the same line twice")
    void receiptLineTwiceIsRejected() {
        InventoryTransfer transfer = newTransfer("send-14");
        addLine(transfer, 11L, PRODUCT_ID, "2");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);
        ReceiptData data = new ReceiptData(null, "receive-6",
                List.of(receivedLine(11L, "2"), receivedLine(11L, "2")));

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_DOCUMENT_LINE"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a receipt that names a line that is not part of the transfer")
    void receiptWithUnknownLineIsRejected() {
        InventoryTransfer transfer = newTransfer("send-15");
        addLine(transfer, 11L, PRODUCT_ID, "2");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-7", receivedLine(999L, "2"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TRANSFER_LINE_NOT_FOUND"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a receipt that leaves a line of the transfer unanswered")
    void receiptWithMissingLineIsRejected() {
        InventoryTransfer transfer = newTransfer("send-16");
        addLine(transfer, 11L, PRODUCT_ID, "2");
        addLine(transfer, 12L, OTHER_PRODUCT_ID, "3");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-8", receivedLine(11L, "2"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("TRANSFER_LINES_MISSING"));
        verifyNoInteractions(ledger);
    }

    @ParameterizedTest(name = "received quantity {0} is rejected")
    @CsvSource({"-1", "-0.001"})
    @DisplayName("Rejects a negative received quantity")
    void negativeReceivedQuantityIsRejected(String quantity) {
        InventoryTransfer transfer = newTransfer("send-17");
        addLine(transfer, 11L, PRODUCT_ID, "5");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-9", receivedLine(11L, quantity))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_RECEIVED_QUANTITY"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a receipt without a received quantity")
    void receiptWithoutQuantityIsRejected() {
        InventoryTransfer transfer = newTransfer("send-18");
        addLine(transfer, 11L, PRODUCT_ID, "5");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);
        ReceiptData data = receipt("receive-10", new ReceiptData.LineData(11L, null, List.of()));

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, data))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_RECEIVED_QUANTITY"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a receipt of more units than were sent")
    void receivedMoreThanSentIsRejected() {
        InventoryTransfer transfer = newTransfer("send-19");
        addLine(transfer, 11L, PRODUCT_ID, "5");
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-11", receivedLine(11L, "5.001"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RECEIVED_EXCEEDS_SENT"));
        verifyNoInteractions(ledger);
    }

    @Test
    @DisplayName("Rejects a received serial number that was not sent in the transfer")
    void serialNotSentIsRejected() {
        InventoryTransfer transfer = newTransfer("send-20");
        InventoryTransferLine line = addLine(transfer, 11L, PRODUCT_ID, "1");
        line.addSerial("SN-1", null, Map.of());
        when(transfers.findForUpdate(TRANSFER_ID)).thenReturn(Optional.of(transfer));
        when(branches.operates(DESTINATION_BRANCH_ID)).thenReturn(true);
        when(products.find(PRODUCT_ID)).thenReturn(Optional.of(product("LIST")));

        assertThatThrownBy(() -> service.receive(TRANSFER_ID, receipt("receive-12",
                receivedLine(11L, "1", "SN-9"))))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("SERIAL_NOT_IN_TRANSFER");
                    assertThat(e.getArguments()).containsExactly("SN-9");
                });
        verifyNoInteractions(ledger);
    }

    // Helpers

    private static TransferData send(Long origin, long destination, String key,
                                     List<TransferData.LineData> lines) {
        return new TransferData(origin, destination, null, key, lines);
    }

    private static TransferData.LineData line(long productId, String quantity) {
        return new TransferData.LineData(productId, new BigDecimal(quantity), List.of());
    }

    private static ReceiptData receipt(String key, ReceiptData.LineData... lines) {
        return new ReceiptData(null, key, List.of(lines));
    }

    private static ReceiptData.LineData receivedLine(long lineId, String quantity, String... serials) {
        return new ReceiptData.LineData(lineId, new BigDecimal(quantity), List.of(serials));
    }

    private static InventoryTransfer newTransfer(String sendKey) {
        return new InventoryTransfer("TR-CEN-000001", ORIGIN_BRANCH_ID, DESTINATION_BRANCH_ID, null, sendKey,
                SENT_AT, USER_ID);
    }

    private static InventoryTransferLine addLine(InventoryTransfer transfer, long lineId, long productId,
                                                 String quantity) {
        InventoryTransferLine line = transfer.addLine(productId, new BigDecimal(quantity), new BigDecimal("10.0000"));
        ReflectionTestUtils.setField(line, "id", lineId);
        return line;
    }

    private static SaleableProduct product(String serialMode) {
        return new SaleableProduct(PRODUCT_ID, "SKU-1", "Milk 1 L", true, false, new BigDecimal("10.0000"), "GOOD",
                true, serialMode, 7L, BigDecimal.ZERO, true);
    }
}
