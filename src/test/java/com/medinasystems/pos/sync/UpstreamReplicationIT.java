package com.medinasystems.pos.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;
import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.StoreNodeHarness;
import com.medinasystems.pos.sync.application.CentralUploadService;
import com.medinasystems.pos.sync.application.SyncProtocol.UploadItem;
import com.medinasystems.pos.sync.application.SyncProtocol.UploadResult;
import com.medinasystems.pos.sync.infrastructure.SyncOutboxRepository;
import com.medinasystems.pos.sync.infrastructure.SyncOutboxRepository.PendingRow;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Covers IT-12 (upstream replication) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": a sale made
 * on a store reaches the central node; sent twice it is stored once; and a sale with an id outside the store's range is
 * rejected.
 *
 * <p>The store uploads through its own sync cycle; the repeated and the altered uploads go to the central upload
 * service, the same one the sync endpoint calls; the results are read through the central API (see
 * {@link StoreNodeHarness}).
 */
class UpstreamReplicationIT extends StoreNodeHarness {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private CentralUploadService uploads;

    @Test
    @DisplayName("A sale of the store reaches the central node with its lines and payments, with the same id")
    void saleReachesTheCentralNode() {
        long saleId = paidSale();
        assertThat(pendingSale(saleId)).isNotNull();

        syncStore();

        Reply central = centralApi.get("/api/v1/sales/" + saleId, centralToken).ok();
        assertThat(central.<String>read("$.status")).isEqualTo("PAID");
        assertThat(central.<List<Object>>read("$.lines")).hasSize(1);
        assertThat(central.<List<Object>>read("$.payments")).hasSize(1);
        assertThat(pendingSale(saleId)).as("uploaded, so no longer pending").isNull();
    }

    @Test
    @DisplayName("A sale sent twice is stored once: again under its outbox id and again under a new one")
    void saleSentTwiceIsStoredOnce() {
        long saleId = paidSale();
        PendingRow row = pendingSale(saleId);
        syncStore();
        String receipt = centralApi.get("/api/v1/sales/" + saleId, centralToken).ok().read("$.receiptNumber");

        UploadResult sameItem = upload(row.id(), row.payloadJson());
        UploadResult newItem = upload(row.id() + 999_000_000L, row.payloadJson());

        assertThat(sameItem.result()).isEqualTo("ACCEPTED");
        assertThat(newItem.result()).isEqualTo("ACCEPTED");
        assertThat(centralApi.get("/api/v1/sales?search=" + receipt, centralToken).ok().readLong("$.totalElements"))
                .isOne();
        Reply central = centralApi.get("/api/v1/sales/" + saleId, centralToken).ok();
        assertThat(central.<List<Object>>read("$.lines")).hasSize(1);
        assertThat(central.<List<Object>>read("$.payments")).hasSize(1);
    }

    @Test
    @DisplayName("Rejects a sale whose id is outside the store's range, and stores nothing of it")
    void saleOutsideTheRangeIsRejected() {
        long saleId = paidSale();
        PendingRow row = pendingSale(saleId);
        long outsideId = 5L;
        // Only the sale's own id changes; it now belongs to the central node's range.
        ObjectNode payload = (ObjectNode) JSON.readTree(row.payloadJson());
        payload.put("id", outsideId);

        UploadResult result = upload(row.id() + 888_000_000L, payload.toString());

        assertThat(result.result()).isEqualTo("REJECTED");
        assertThat(result.code()).isEqualTo("ID_OUT_OF_RANGE");
        assertThat(centralApi.get("/api/v1/sales/" + outsideId, centralToken).status()).isEqualTo(404);
    }

    @Test
    @DisplayName("Refuses an upload to the sync endpoint without a valid store token")
    void uploadNeedsTheStoreToken() {
        Reply reply = centralApi.post("/api/v1/sync/uploads", null, "{\"items\":[]}");

        assertThat(reply.status()).isEqualTo(401);
    }

    private static long paidSale() {
        return checkout("1", "115.00", "115.00").ok().readLong("$.id");
    }

    /** The store's pending upload of the sale, or null once it was uploaded. */
    private static PendingRow pendingSale(long saleId) {
        return store.getBean(SyncOutboxRepository.class).findPending(10_000).stream()
                .filter(row -> "SALE_PAID".equals(row.eventType()))
                .filter(row -> JsonPath.<Number>read(row.payloadJson(), "$.id").longValue() == saleId)
                .findFirst().orElse(null);
    }

    /** Hands one SALE_PAID item of the harness store to the central upload service. */
    private UploadResult upload(long outboxId, String payloadJson) {
        UploadItem item = new UploadItem(outboxId, "SALE_PAID", JSON.readTree(payloadJson));
        return uploads.upload(storeNodeId, List.of(item)).results().getFirst();
    }
}
