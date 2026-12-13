package com.medinasystems.pos.sales.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;
import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.StoreNodeHarness;
import com.medinasystems.pos.sync.infrastructure.SyncOutboxRepository;

/**
 * Covers IT-07 (complete sale) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": charging a sale on a
 * store saves the sale, its lines, its payments, its receipt number, its stock movement and its upload to the central
 * node in a single transaction. Everything is read through the store's API and services (see {@link StoreNodeHarness}).
 */
class SaleIT extends StoreNodeHarness {

    @Test
    @DisplayName("Saves the sale with its line, payment, receipt number, change and totals")
    void savesTheWholeSale() {
        Reply sale = checkout("2", "230.00", "250.00");

        assertThat(sale.status()).as(sale.body()).isEqualTo(201);
        assertThat(sale.<String>read("$.status")).isEqualTo("PAID");
        assertThat(sale.<String>read("$.receiptNumber")).startsWith("HARN-001-");
        assertThat(sale.readMoney("$.totals.total")).isEqualByComparingTo("230.00");
        assertThat(sale.readMoney("$.totals.taxableAmount15")).isEqualByComparingTo("200.00");
        assertThat(sale.readMoney("$.totals.taxTotal")).isEqualByComparingTo("30.00");
        assertThat(sale.readMoney("$.changeDue")).isEqualByComparingTo("20.00");
        assertThat(sale.readLong("$.cashSessionId")).isEqualTo(cashSessionId);
    }

    @Test
    @DisplayName("Saves line, payment, stock movement and upload with the sale, all with ids of the store range")
    void savesEveryPartOfTheSale() {
        BigDecimal stockBefore = storeStock();

        long id = checkout("2", "230.00", "230.00").ok().readLong("$.id");

        Reply saved = storeApi.get("/api/v1/sales/" + id, storeToken).ok();
        assertThat(id).isGreaterThan(STORE_NODE_NUMBER * 1_000_000_000L);
        assertThat(saved.<List<Object>>read("$.lines")).hasSize(1);
        assertThat(saved.<List<Object>>read("$.payments")).hasSize(1);
        assertThat(storeStock()).isEqualByComparingTo(stockBefore.subtract(new BigDecimal("2")));
        assertThat(storeApi.get("/api/v1/inventory/movements?productId=" + productId + "&type=SALE_OUT&size=100",
                storeToken).ok().<List<Number>>read("$.content[*].referenceId"))
                .extracting(Number::longValue).contains(id);
        assertThat(pendingUploadIds("SALE_PAID")).contains(id);
    }

    @Test
    @DisplayName("Numbers the receipts of the register one after another")
    void numbersReceiptsInSequence() {
        String first = checkout("1", "115.00", "115.00").ok().read("$.receiptNumber");
        String second = checkout("1", "115.00", "115.00").ok().read("$.receiptNumber");

        assertThat(sequence(second)).isEqualTo(sequence(first) + 1);
    }

    @Test
    @DisplayName("A refused sale leaves nothing behind: no sale, no stock change, no upload, no receipt number used")
    void refusedSaleLeavesNothing() {
        String before = checkout("1", "115.00", "115.00").ok().read("$.receiptNumber");
        long sales = saleCount();
        BigDecimal stock = storeStock();
        int uploads = pendingUploads();

        Reply refused = checkout("1", "100.00", "100.00");

        assertThat(refused.status()).as(refused.body()).isEqualTo(422);
        assertThat(refused.<String>read("$.code")).isEqualTo("PAYMENTS_DO_NOT_MATCH_TOTAL");
        assertThat(saleCount()).isEqualTo(sales);
        assertThat(storeStock()).isEqualByComparingTo(stock);
        assertThat(pendingUploads()).isEqualTo(uploads);
        String after = checkout("1", "115.00", "115.00").ok().read("$.receiptNumber");
        assertThat(sequence(after)).isEqualTo(sequence(before) + 1);
    }

    @Test
    @DisplayName("The same idempotency key charges once: the second call returns the first sale with 200")
    void sameIdempotencyKeyChargesOnce() {
        String key = UUID.randomUUID().toString();
        Reply first = checkout("1", "115.00", "115.00", key);
        long sales = saleCount();
        Reply again = checkout("1", "115.00", "115.00", key);

        assertThat(first.status()).isEqualTo(201);
        assertThat(again.status()).isEqualTo(200);
        assertThat(again.readLong("$.id")).isEqualTo(first.readLong("$.id"));
        assertThat(saleCount()).isEqualTo(sales);
    }

    /** Sales of the store, as the sales list counts them. */
    private static long saleCount() {
        return storeApi.get("/api/v1/sales?size=1", storeToken).ok().readLong("$.totalElements");
    }

    /** Ids of the documents of one type the store still has to upload. */
    private static List<Long> pendingUploadIds(String eventType) {
        return store.getBean(SyncOutboxRepository.class).findPending(10_000).stream()
                .filter(row -> eventType.equals(row.eventType()))
                .map(row -> JsonPath.<Number>read(row.payloadJson(), "$.id").longValue())
                .toList();
    }

    /** The consecutive part of a receipt number: the digits after the register prefix. */
    private static long sequence(String receiptNumber) {
        return Long.parseLong(receiptNumber.substring(receiptNumber.lastIndexOf('-') + 1));
    }
}
