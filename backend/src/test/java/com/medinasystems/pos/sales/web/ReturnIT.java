package com.medinasystems.pos.sales.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.StoreNodeHarness;
import com.medinasystems.pos.support.TestData;

/**
 * Covers IT-08 (return) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": a return on a store saves
 * the return document, gives the money back the same day or issues a credit note on a later day, and brings the product
 * back to the inventory. Everything is read through the store's API (see {@link StoreNodeHarness}).
 */
class ReturnIT extends StoreNodeHarness {

    @Test
    @DisplayName("Same day: refunds in cash, saves the return and brings the unit back to the inventory")
    void sameDayReturnIsRefundedInCash() {
        long saleId = paidSale();
        BigDecimal stock = storeStock();

        Reply returned = returnOneUnit(saleId, "[{\"paymentMethodCode\":\"CASH\",\"amount\":115.00}]");

        assertThat(returned.status()).as(returned.body()).isIn(200, 201);
        long returnId = returned.<Number>read("$.id").longValue();
        Reply saved = storeApi.get("/api/v1/sales/" + returnId, storeToken).ok();
        assertThat(returned.<String>read("$.type")).isEqualTo("RETURN");
        assertThat(returned.<String>read("$.refundMethod")).isEqualTo("CASH");
        assertThat(returned.readMoney("$.totals.total")).isEqualByComparingTo("115.00");
        assertThat(returned.readLong("$.originalSaleId")).isEqualTo(saleId);
        assertThat(saved.body()).doesNotContain("\"creditNote\":{");
        assertThat(saved.<List<Object>>read("$.payments")).hasSize(1);
        assertThat(storeStock()).isEqualByComparingTo(stock.add(BigDecimal.ONE));
        assertThat(returnMovements()).contains(returnId);
    }

    @Test
    @DisplayName("Later day: issues a credit note for the return amount and brings the unit back to the inventory")
    void laterDayReturnIssuesCreditNote() {
        long saleId = paidSale();
        paidTwoDaysAgo(saleId);
        BigDecimal stock = storeStock();

        Reply returned = returnOneUnit(saleId, "[]");

        assertThat(returned.status()).as(returned.body()).isIn(200, 201);
        long returnId = returned.<Number>read("$.id").longValue();
        assertThat(returned.<String>read("$.refundMethod")).isEqualTo("CREDIT_NOTE");
        assertThat(returned.readMoney("$.creditNote.amount")).isEqualByComparingTo("115.00");
        assertThat(returned.readMoney("$.creditNote.balance")).isEqualByComparingTo("115.00");
        Reply note = storeApi.get("/api/v1/credit-notes/" + returned.readLong("$.creditNote.id"), storeToken).ok();
        assertThat(note.<String>read("$.status")).isEqualTo("ACTIVE");
        assertThat(note.readLong("$.returnSaleId")).isEqualTo(returnId);
        assertThat(storeApi.get("/api/v1/sales/" + returnId, storeToken).ok().<List<Object>>read("$.payments"))
                .isEmpty();
        assertThat(storeStock()).isEqualByComparingTo(stock.add(BigDecimal.ONE));
        assertThat(returnMovements()).contains(returnId);
    }

    @Test
    @DisplayName("Later day: refusing a cash refund, because only a credit note is allowed, leaves nothing behind")
    void laterDayCashRefundIsRefused() {
        long saleId = paidSale();
        paidTwoDaysAgo(saleId);
        long returns = returnCount();
        BigDecimal stock = storeStock();

        Reply refused = returnOneUnit(saleId, "[{\"paymentMethodCode\":\"CASH\",\"amount\":115.00}]");

        assertThat(refused.status()).as(refused.body()).isEqualTo(422);
        assertThat(refused.<String>read("$.code")).isEqualTo("REFUND_METHOD_NOT_ALLOWED");
        assertThat(returnCount()).isEqualTo(returns);
        assertThat(storeStock()).isEqualByComparingTo(stock);
    }

    @Test
    @DisplayName("Cannot return more than was sold: once both units came back, a third return is refused")
    void cannotReturnMoreThanSold() {
        long saleId = paidSale();
        long lineId = lineOf(saleId);
        returnOneUnit(saleId, lineId, "[{\"paymentMethodCode\":\"CASH\",\"amount\":115.00}]").ok();
        returnOneUnit(saleId, lineId, "[{\"paymentMethodCode\":\"CASH\",\"amount\":115.00}]").ok();

        Reply third = returnOneUnit(saleId, lineId, "[{\"paymentMethodCode\":\"CASH\",\"amount\":115.00}]");

        assertThat(third.status()).as(third.body()).isEqualTo(422);
        assertThat(third.<String>read("$.code")).isIn("RETURN_QUANTITY_EXCEEDED", "SALE_RETURNED", "RETURN_NOT_ALLOWED");
    }

    /** A paid sale of two units of the harness product, 230.00 in cash. */
    private static long paidSale() {
        Reply sale = checkout("2", "230.00", "230.00");
        assertThat(sale.status()).as(sale.body()).isEqualTo(201);
        return sale.readLong("$.id");
    }

    /**
     * Moves the payment date of a sale two days back. There is no API to change when a sale was paid, and a test cannot
     * wait a day, so this one change is made in the store's database; the rest of the sale stays as the API saved it.
     */
    private static void paidTwoDaysAgo(long saleId) {
        store.getBean(JdbcTemplate.class)
                .update("UPDATE sale SET paid_at = paid_at - interval '2 days' WHERE id = ?", saleId);
    }

    private static Reply returnOneUnit(long saleId, String refunds) {
        return returnOneUnit(saleId, lineOf(saleId), refunds);
    }

    /** The line of the sale, as the returnable view lists it. */
    private static long lineOf(long saleId) {
        return storeApi.get("/api/v1/sales/" + saleId + "/returnable", storeToken).ok().readLong("$.lines[0].saleLineId");
    }

    private static Reply returnOneUnit(long saleId, long lineId, String refunds) {
        return storeApi.post("/api/v1/sales/" + saleId + "/returns", storeToken, """
                {"lines":[{"saleLineId":%d,"quantity":1}],"reason":"Customer changed their mind",
                 "refunds":%s,"authorization":{"username":"%s","password":"%s"},"idempotencyKey":"%s"}"""
                .formatted(lineId, refunds, admin, TestData.PASSWORD, UUID.randomUUID()));
    }

    /** Returns of the store, as the sales list counts them. */
    private static long returnCount() {
        return storeApi.get("/api/v1/sales?type=RETURN&size=1", storeToken).ok().readLong("$.totalElements");
    }

    /** The documents behind the RETURN_IN stock movements of the harness product. */
    private static List<Long> returnMovements() {
        return storeApi.get("/api/v1/inventory/movements?productId=" + productId + "&type=RETURN_IN&size=100",
                storeToken).ok().<List<Number>>read("$.content[*].referenceId").stream().map(Number::longValue)
                .toList();
    }
}
