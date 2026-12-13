package com.medinasystems.pos.sales.application;

import static com.medinasystems.pos.sync.UploadPayload.array;
import static com.medinasystems.pos.sync.UploadPayload.bool;
import static com.medinasystems.pos.sync.UploadPayload.decimal;
import static com.medinasystems.pos.sync.UploadPayload.instant;
import static com.medinasystems.pos.sync.UploadPayload.intField;
import static com.medinasystems.pos.sync.UploadPayload.longField;
import static com.medinasystems.pos.sync.UploadPayload.optionalDecimal;
import static com.medinasystems.pos.sync.UploadPayload.optionalLong;
import static com.medinasystems.pos.sync.UploadPayload.optionalText;
import static com.medinasystems.pos.sync.UploadPayload.text;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.medinasystems.pos.cash.CashSessionDirectory;
import com.medinasystems.pos.customer.CustomerDirectory;
import com.medinasystems.pos.sync.StoreIdRanges;
import com.medinasystems.pos.sync.UploadHandler;
import com.medinasystems.pos.sync.UploadOutcome;
import com.medinasystems.pos.sync.UploadPayload.InvalidPayloadException;

import tools.jackson.databind.JsonNode;

/**
 * Central side: stores a paid sale uploaded by a store, with its lines and payments, under the store's own ids. A sale is
 * never revalidated, only checked for completeness and for the branch of the store. Sales are not changed after payment,
 * so a sale that already arrived is accepted without changes. When its cash session has not arrived yet, the item is
 * answered RETRY and nothing is written: the store sends it again in a later cycle. Everything is read and checked before
 * the first write.
 */
@Component
@Profile("central")
public class SaleUploadHandler implements UploadHandler {

    private static final String PAID = "PAID";

    private static final String SALE_COLUMNS = "id, type, internal_number, receipt_number, document_type, branch_id,"
            + " cash_register_id, cash_session_id, cashier_id, customer_id, order_type, status, is_exclusive, subtotal,"
            + " discount_total, exempt_amount, taxable_amount_15, taxable_amount_18, tax_total, total, amount_paid,"
            + " change_due, paid_at, discount_type, discount_value, discount_authorized_by, price_authorized_by, notes,"
            + " idempotency_key, fiscal_status, synced_at, created_at, created_by, updated_at, updated_by, version,"
            + " original_sale_id, original_receipt_number, reason, refund_method, return_authorized_by";

    private static final String LINE_COLUMNS = "id, sale_id, line_number, product_id, sku, description, quantity,"
            + " unit_price, list_price, price_overridden, unit_cost, discount_type, discount_value, discount_amount,"
            + " tax_code, tax_rate, tax_amount, subtotal, total, price_list_id, created_at, created_by, updated_at,"
            + " updated_by, version, original_line_id";

    private static final String SERIAL_COLUMNS = "id, sale_line_id, serial_number, returned, created_at, created_by,"
            + " updated_at, updated_by, version";

    private static final String CREDIT_NOTE_COLUMNS = "id, number, customer_id, return_sale_id, branch_id, amount,"
            + " balance, status, issued_at, synced_at, created_at, created_by, updated_at, updated_by, version";

    private static final String RETURN = "RETURN";

    private static final String PAYMENT_COLUMNS = "id, sale_id, payment_method_id, amount, amount_received, reference,"
            + " card_last4, paid_at, created_at, created_by, updated_at, updated_by, version, credit_note_id,"
            + " redemption_key, credit_note_number";

    private static final Logger log = LoggerFactory.getLogger(SaleUploadHandler.class);

    private final JdbcTemplate jdbc;
    private final CashSessionDirectory sessions;
    private final CustomerDirectory customers;
    private final StoreIdRanges ranges;
    private final CreditNoteRedemptionService redemptions;
    private final Clock clock;

    public SaleUploadHandler(JdbcTemplate jdbc, CashSessionDirectory sessions, CustomerDirectory customers,
                             StoreIdRanges ranges, CreditNoteRedemptionService redemptions, Clock clock) {
        this.jdbc = jdbc;
        this.sessions = sessions;
        this.customers = customers;
        this.ranges = ranges;
        this.redemptions = redemptions;
        this.clock = clock;
    }

    @Override
    public String eventType() {
        return SaleDocument.EVENT_TYPE;
    }

    @Override
    public UploadOutcome apply(long storeNodeId, Long storeBranchId, JsonNode payload) {
        try {
            return store(storeNodeId, payload, storeBranchId);
        } catch (InvalidPayloadException ex) {
            return UploadOutcome.rejected("INVALID_PAYLOAD");
        }
    }

    private UploadOutcome store(long storeNodeId, JsonNode payload, Long storeBranchId) {
        long id = longField(payload, "id");
        long branchId = longField(payload, "branchId");
        if (storeBranchId == null || !storeBranchId.equals(branchId)) {
            return UploadOutcome.rejected("BRANCH_MISMATCH");
        }
        if (!PAID.equals(text(payload, "status"))) {
            return UploadOutcome.rejected("INVALID_PAYLOAD");
        }
        if (!idsInRange(storeNodeId, payload)) {
            return UploadOutcome.rejected("ID_OUT_OF_RANGE");
        }
        boolean isReturn = RETURN.equals(text(payload, "type"));
        long cashSessionId = longField(payload, "cashSessionId");
        long customerId = longField(payload, "customerId");
        Instant receivedAt = clock.instant();
        Object[] sale = saleRow(payload, id, receivedAt);
        List<Object[]> lines = lineRows(id, array(payload, "lines"));
        List<Object[]> payments = paymentRows(id, array(payload, "payments"));
        // A return refunded with a credit note has no payments: its refund is the note.
        if (lines.isEmpty() || (payments.isEmpty() && !isReturn)) {
            return UploadOutcome.rejected("INVALID_PAYLOAD");
        }

        Long stored = jdbc.queryForObject("SELECT count(*) FROM sale WHERE id = ?", Long.class, id);
        if (stored != null && stored > 0) {
            return UploadOutcome.accepted();
        }
        if (!sessions.exists(cashSessionId)) {
            return UploadOutcome.retry("CASH_SESSION_MISSING");
        }
        // The customer may still be on its way from the central node: the store sends the sale again later.
        if (customers.find(customerId).isEmpty()) {
            return UploadOutcome.retry("CUSTOMER_MISSING");
        }
        if (isReturn) {
            UploadOutcome returnCheck = checkReturn(payload);
            if (returnCheck != null) {
                return returnCheck;
            }
        }

        jdbc.update("INSERT INTO sale (" + SALE_COLUMNS + ") VALUES (" + placeholders(41) + ")", sale);
        String lineSql = "INSERT INTO sale_line (" + LINE_COLUMNS + ") VALUES (" + placeholders(26) + ")";
        for (Object[] line : lines) {
            jdbc.update(lineSql, line);
        }
        String serialSql = "INSERT INTO sale_line_serial (" + SERIAL_COLUMNS + ") VALUES (" + placeholders(9) + ")";
        for (Object[] serial : serialRows(array(payload, "lines"))) {
            jdbc.update(serialSql, serial);
        }
        String paymentSql = "INSERT INTO payment (" + PAYMENT_COLUMNS + ") VALUES (" + placeholders(16) + ")";
        for (Object[] payment : payments) {
            jdbc.update(paymentSql, payment);
        }
        confirmRedemptions(id, storeNodeId, payload);
        if (isReturn) {
            JsonNode note = creditNoteOf(payload);
            if (note != null) {
                jdbc.update("INSERT INTO credit_note (" + CREDIT_NOTE_COLUMNS + ") VALUES (" + placeholders(15) + ")",
                        creditNoteRow(note, receivedAt));
            }
            applyReturn(storeNodeId, payload, receivedAt);
        }
        return UploadOutcome.accepted();
    }

    /**
     * Each credit note payment of the sale confirms its redemption. A redemption missing on this node, or released, does not
     * stop the sale: the central node does not revalidate, so it only notes it in the log.
     */
    private void confirmRedemptions(long saleId, long storeNodeId, JsonNode payload) {
        for (JsonNode payment : array(payload, "payments")) {
            String redemptionKey = optionalText(payment, "redemptionKey");
            if (redemptionKey != null && !redemptions.confirm(redemptionKey, storeNodeId, saleId)) {
                log.warn("Credit note redemption of sale {} from store node {} is missing or released", saleId,
                        storeNodeId);
            }
        }
    }

    /**
     * A return needs its original sale and its original lines on this node. The business rules were checked by the store,
     * and the returned quantity is not checked against the line here: a return made offline can meet another one, and
     * {@link #applyReturn} caps the quantity and records the excess. Null when the return can be written.
     */
    private UploadOutcome checkReturn(JsonNode payload) {
        Long originalSaleId = optionalLong(payload, "originalSaleId");
        if (originalSaleId == null) {
            return UploadOutcome.rejected("INVALID_PAYLOAD");
        }
        Long originals = jdbc.queryForObject("SELECT count(*) FROM sale WHERE id = ?", Long.class, originalSaleId);
        if (originals == null || originals == 0) {
            return UploadOutcome.retry("ORIGINAL_SALE_MISSING");
        }
        for (JsonNode line : array(payload, "lines")) {
            Long originalLineId = optionalLong(line, "originalLineId");
            if (originalLineId == null) {
                return UploadOutcome.rejected("INVALID_PAYLOAD");
            }
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT sale_id, quantity, returned_quantity FROM sale_line WHERE id = ?", originalLineId);
            if (rows.isEmpty()) {
                return UploadOutcome.retry("ORIGINAL_LINE_MISSING");
            }
            if (((Number) rows.get(0).get("sale_id")).longValue() != originalSaleId) {
                return UploadOutcome.rejected("INVALID_PAYLOAD");
            }
        }
        return null;
    }

    /**
     * Moves the returned quantities onto the original lines and sets the status of the original sale: RETURNED when every
     * line is fully returned, PARTIALLY_RETURNED otherwise. When the returned quantity would pass the line quantity (an
     * offline return met another one), the line is capped at its quantity and the excess is recorded in
     * {@code sale_return_conflict} for review; the document itself is accepted. The claims of the return are confirmed.
     */
    private void applyReturn(long storeNodeId, JsonNode payload, Instant receivedAt) {
        Timestamp now = Timestamp.from(receivedAt);
        long returnSaleId = longField(payload, "id");
        long originalSaleId = optionalLong(payload, "originalSaleId");
        String by = text(payload, "createdBy");
        String claimKey = text(payload, "idempotencyKey");
        for (JsonNode line : array(payload, "lines")) {
            long originalLineId = optionalLong(line, "originalLineId");
            for (JsonNode serial : array(line, "serials")) {
                jdbc.update("UPDATE sale_line_serial SET returned = true, updated_at = ?, updated_by = ?,"
                        + " version = version + 1 WHERE sale_line_id = ? AND serial_number = ?", now, by, originalLineId,
                        text(serial, "serialNumber"));
            }
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT quantity, returned_quantity FROM sale_line WHERE id = ? FOR UPDATE", originalLineId);
            BigDecimal quantity = (BigDecimal) row.get("quantity");
            BigDecimal returned = ((BigDecimal) row.get("returned_quantity")).add(decimal(line, "quantity"));
            BigDecimal excess = returned.subtract(quantity).max(BigDecimal.ZERO);
            jdbc.update("UPDATE sale_line SET returned_quantity = ?, updated_at = ?, updated_by = ?,"
                    + " version = version + 1 WHERE id = ?", returned.min(quantity), now, by, originalLineId);
            if (excess.signum() > 0) {
                jdbc.update("INSERT INTO sale_return_conflict (sale_id, sale_line_id, return_sale_id, store_node_id,"
                        + " excess_quantity, created_at, created_by, updated_at, updated_by, version)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0)", originalSaleId, originalLineId, returnSaleId,
                        storeNodeId, excess, now, by, now, by);
                log.info("Return {} exceeds line {} by {}: recorded as a conflict", returnSaleId, originalLineId,
                        excess);
            }
            jdbc.update("UPDATE sale_return_claim SET status = 'CONFIRMED', return_sale_id = ?, updated_at = ?,"
                    + " updated_by = ?, version = version + 1 WHERE claim_key = ? AND sale_line_id = ?",
                    returnSaleId, now, by, claimKey, originalLineId);
        }
        jdbc.update("UPDATE sale SET status = CASE WHEN EXISTS (SELECT 1 FROM sale_line WHERE sale_id = ?"
                + " AND returned_quantity < quantity) THEN 'PARTIALLY_RETURNED' ELSE 'RETURNED' END,"
                + " updated_at = ?, updated_by = ?, version = version + 1 WHERE id = ?",
                originalSaleId, now, by, originalSaleId);
    }

    /** The serial rows of the lines, with the 9 values of SERIAL_COLUMNS: each one is written with its line's id. */
    private static List<Object[]> serialRows(JsonNode lines) {
        List<Object[]> rows = new ArrayList<>();
        for (JsonNode line : lines) {
            for (JsonNode serial : array(line, "serials")) {
                rows.add(new Object[] {
                    longField(serial, "id"),
                    longField(line, "id"),
                    text(serial, "serialNumber"),
                    bool(serial, "returned"),
                    timestamp(instant(serial, "createdAt")),
                    text(serial, "createdBy"),
                    timestamp(instant(serial, "updatedAt")),
                    text(serial, "updatedBy"),
                    intField(serial, "version")
                });
            }
        }
        return rows;
    }

    /** The credit note of a return, or null when the return issued none. */
    private static JsonNode creditNoteOf(JsonNode payload) {
        JsonNode note = payload.get("creditNote");
        return note == null || note.isNull() ? null : note;
    }

    /** The 15 values of CREDIT_NOTE_COLUMNS. */
    private static Object[] creditNoteRow(JsonNode n, Instant receivedAt) {
        return new Object[] {
            longField(n, "id"),
            text(n, "number"),
            longField(n, "customerId"),
            longField(n, "returnSaleId"),
            longField(n, "branchId"),
            decimal(n, "amount"),
            decimal(n, "balance"),
            text(n, "status"),
            timestamp(instant(n, "issuedAt")),
            Timestamp.from(receivedAt),
            timestamp(instant(n, "createdAt")),
            text(n, "createdBy"),
            timestamp(instant(n, "updatedAt")),
            text(n, "updatedBy"),
            intField(n, "version")
        };
    }

    /**
     * Every id the store created for this sale lies in the store's range: the sale, its internal number, its lines and its
     * payments. Checked before anything is written.
     */
    private boolean idsInRange(long storeNodeId, JsonNode payload) {
        if (!ranges.contains(storeNodeId, longField(payload, "id"))
                || !ranges.contains(storeNodeId, longField(payload, "internalNumber"))) {
            return false;
        }
        for (JsonNode line : array(payload, "lines")) {
            if (!ranges.contains(storeNodeId, longField(line, "id"))) {
                return false;
            }
            for (JsonNode serial : array(line, "serials")) {
                if (!ranges.contains(storeNodeId, longField(serial, "id"))) {
                    return false;
                }
            }
        }
        for (JsonNode payment : array(payload, "payments")) {
            if (!ranges.contains(storeNodeId, longField(payment, "id"))) {
                return false;
            }
        }
        JsonNode note = creditNoteOf(payload);
        return note == null || ranges.contains(storeNodeId, longField(note, "id"));
    }

    /** The 41 values of SALE_COLUMNS, in that order. synced_at is the moment the central node received the sale. */
    private static Object[] saleRow(JsonNode p, long id, Instant receivedAt) {
        return new Object[] {
            id,
            text(p, "type"),
            longField(p, "internalNumber"),
            text(p, "receiptNumber"),
            text(p, "documentType"),
            longField(p, "branchId"),
            longField(p, "cashRegisterId"),
            longField(p, "cashSessionId"),
            longField(p, "cashierId"),
            longField(p, "customerId"),
            text(p, "orderType"),
            text(p, "status"),
            bool(p, "exclusive"),
            decimal(p, "subtotal"),
            decimal(p, "discountTotal"),
            decimal(p, "exemptAmount"),
            decimal(p, "taxableAmount15"),
            decimal(p, "taxableAmount18"),
            decimal(p, "taxTotal"),
            decimal(p, "total"),
            decimal(p, "amountPaid"),
            decimal(p, "changeDue"),
            timestamp(instant(p, "paidAt")),
            optionalText(p, "discountType"),
            optionalDecimal(p, "discountValue"),
            optionalLong(p, "discountAuthorizedBy"),
            optionalLong(p, "priceAuthorizedBy"),
            optionalText(p, "notes"),
            text(p, "idempotencyKey"),
            text(p, "fiscalStatus"),
            Timestamp.from(receivedAt),
            timestamp(instant(p, "createdAt")),
            text(p, "createdBy"),
            timestamp(instant(p, "updatedAt")),
            text(p, "updatedBy"),
            intField(p, "version"),
            optionalLong(p, "originalSaleId"),
            optionalText(p, "originalReceiptNumber"),
            optionalText(p, "reason"),
            optionalText(p, "refundMethod"),
            optionalLong(p, "returnAuthorizedBy")
        };
    }

    /** The 26 values of LINE_COLUMNS for each line. */
    private static List<Object[]> lineRows(long saleId, JsonNode lines) {
        List<Object[]> rows = new ArrayList<>(lines.size());
        for (JsonNode l : lines) {
            rows.add(new Object[] {
                longField(l, "id"),
                saleId,
                intField(l, "lineNumber"),
                longField(l, "productId"),
                text(l, "sku"),
                text(l, "description"),
                decimal(l, "quantity"),
                decimal(l, "unitPrice"),
                decimal(l, "listPrice"),
                bool(l, "priceOverridden"),
                optionalDecimal(l, "unitCost"),
                optionalText(l, "discountType"),
                optionalDecimal(l, "discountValue"),
                decimal(l, "discountAmount"),
                text(l, "taxCode"),
                decimal(l, "taxRate"),
                decimal(l, "taxAmount"),
                decimal(l, "subtotal"),
                decimal(l, "total"),
                optionalLong(l, "priceListId"),
                timestamp(instant(l, "createdAt")),
                text(l, "createdBy"),
                timestamp(instant(l, "updatedAt")),
                text(l, "updatedBy"),
                intField(l, "version"),
                optionalLong(l, "originalLineId")
            });
        }
        return rows;
    }

    /** The 15 values of PAYMENT_COLUMNS for each payment. */
    private static List<Object[]> paymentRows(long saleId, JsonNode payments) {
        List<Object[]> rows = new ArrayList<>(payments.size());
        for (JsonNode p : payments) {
            rows.add(new Object[] {
                longField(p, "id"),
                saleId,
                longField(p, "paymentMethodId"),
                decimal(p, "amount"),
                optionalDecimal(p, "amountReceived"),
                optionalText(p, "reference"),
                optionalText(p, "cardLast4"),
                timestamp(instant(p, "paidAt")),
                timestamp(instant(p, "createdAt")),
                text(p, "createdBy"),
                timestamp(instant(p, "updatedAt")),
                text(p, "updatedBy"),
                intField(p, "version"),
                optionalLong(p, "creditNoteId"),
                optionalText(p, "redemptionKey"),
                optionalText(p, "creditNoteNumber")
            });
        }
        return rows;
    }

    private static String placeholders(int count) {
        return String.join(", ", Collections.nCopies(count, "?"));
    }

    private static Timestamp timestamp(Instant instant) {
        return Timestamp.from(instant);
    }
}
