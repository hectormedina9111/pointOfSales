package com.medinasystems.pos.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.medinasystems.pos.catalog.application.CategoryData;
import com.medinasystems.pos.catalog.application.CategoryService;
import com.medinasystems.pos.support.Reply;
import com.medinasystems.pos.support.StoreNodeHarness;
import com.medinasystems.pos.support.TestData;
import com.medinasystems.pos.sync.application.CentralSyncService;
import com.medinasystems.pos.sync.application.SyncProtocol.Change;
import com.medinasystems.pos.sync.application.SyncProtocol.ChangesPage;
import com.medinasystems.pos.sync.application.SyncStatusService;

/**
 * Covers IT-11 (downstream replication) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": a change of
 * master data in the central node is recorded in its change log in the same transaction, and the store applies it.
 *
 * <p>Changes are made through the central API and services, the log is read through the central sync service (what
 * stores download), and the store is checked through its own API (see {@link StoreNodeHarness}).
 */
class DownstreamReplicationIT extends StoreNodeHarness {

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private CategoryService categories;

    @Autowired
    private CentralSyncService centralSync;

    @Test
    @DisplayName("Records a central change in the change log with its transaction, and nothing when it rolls back")
    void centralChangeIsLoggedWithItsTransaction() {
        long before = centralSync.snapshotVersion().version();
        long kept = transactions.execute(status -> categories.create(category("Kept")).id());
        long afterKept = centralSync.snapshotVersion().version();
        transactions.executeWithoutResult(status -> {
            categories.create(category("Rolled back"));
            status.setRollbackOnly();
        });

        assertThat(changesSince(before)).anySatisfy(change -> {
            assertThat(change.entity()).isEqualTo("category");
            assertThat(change.entityId()).isEqualTo(kept);
            assertThat(change.operation()).isEqualTo("UPSERT");
        });
        assertThat(changesSince(afterKept)).noneMatch(change -> "category".equals(change.entity()));
    }

    @Test
    @DisplayName("The store applies a new category, a rename and a deactivation made on the central node")
    void storeAppliesCreatesUpdatesAndDeactivations() {
        String name = TestData.unique("Created");
        long id = centralApi.post("/api/v1/categories", centralToken, "{\"name\":\"%s\"}".formatted(name))
                .ok().readLong("$.id");
        syncStore();

        assertThat(storeApi.get("/api/v1/categories/" + id, storeToken).ok().<String>read("$.name")).isEqualTo(name);

        centralApi.put("/api/v1/categories/" + id, centralToken, "{\"name\":\"Renamed\",\"active\":true}").ok();
        syncStore();
        assertThat(storeApi.get("/api/v1/categories/" + id, storeToken).ok().<String>read("$.name"))
                .isEqualTo("Renamed");

        centralApi.delete("/api/v1/categories/" + id, centralToken).ok();
        syncStore();
        assertThat(storeApi.get("/api/v1/categories/" + id, storeToken).ok().<Boolean>read("$.active")).isFalse();
        assertStoreIsUpToDate();
    }

    @Test
    @DisplayName("A bulk change made in one central transaction, larger than a download page, reaches the store complete")
    void bulkChangeArrivesComplete() {
        int rows = 600;
        long before = centralSync.snapshotVersion().version();
        long storeCategoriesBefore = storeCategoryCount();
        transactions.executeWithoutResult(status -> {
            for (int i = 0; i < rows; i++) {
                categories.create(category("Bulk " + i));
            }
        });

        assertThat(changesSince(before)).filteredOn(change -> "category".equals(change.entity())).hasSize(rows);

        syncStore();

        assertThat(storeCategoryCount()).isEqualTo(storeCategoriesBefore + rows);
        assertStoreIsUpToDate();
    }

    private static CategoryData category(String prefix) {
        return new CategoryData(TestData.unique(prefix), null, true);
    }

    /** Every change after a version, page after page, as a store downloads them. */
    private List<Change> changesSince(long version) {
        List<Change> changes = new java.util.ArrayList<>();
        ChangesPage page;
        long since = version;
        do {
            page = centralSync.changes(since, 500);
            changes.addAll(page.changes());
            since = page.lastVersion();
        } while (page.hasMore());
        return changes;
    }

    private static long storeCategoryCount() {
        Reply page = storeApi.get("/api/v1/categories?size=1", storeToken).ok();
        return page.readLong("$.totalElements");
    }

    /** The store applied every change of the central node, and the central node knows it. */
    private void assertStoreIsUpToDate() {
        long latest = centralSync.snapshotVersion().version();
        long applied = store.getBean(SyncStatusService.class).status().lastAppliedVersion();
        long acknowledged = centralApi.get("/api/v1/store-nodes/" + storeNodeId, centralToken).ok()
                .readLong("$.lastDownloadVersion");

        assertThat(applied).isEqualTo(latest);
        assertThat(acknowledged).isEqualTo(latest);
    }
}
