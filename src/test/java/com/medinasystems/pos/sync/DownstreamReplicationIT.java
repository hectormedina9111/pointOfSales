package com.medinasystems.pos.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.medinasystems.pos.PosApplication;
import com.medinasystems.pos.TestcontainersConfiguration;
import com.medinasystems.pos.sync.application.StoreReplicator;
import com.medinasystems.pos.sync.domain.StoreNode;
import com.medinasystems.pos.sync.infrastructure.StoreNodeRepository;

/**
 * Covers IT-11 (downstream replication) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas": a change
 * of master data in the central node is written to sync_change_log in the same transaction, and a store applies it.
 *
 * <p>Two real nodes run in this test, each with its own PostgreSQL database: the central node is the test's own
 * application context, on a random port, and the store is a second context started against it. The store gets a
 * credential as an approved store would, and each test runs one sync cycle of the store by hand.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
class DownstreamReplicationIT {

    /** The store's own database, separate from the central one. */
    private static final PostgreSQLContainer STORE_DATABASE = new PostgreSQLContainer("postgres:17-alpine");

    private static ConfigurableApplicationContext store;

    @LocalServerPort
    private int centralPort;

    @Autowired
    private JdbcTemplate central;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private StoreNodeRepository storeNodes;

    @BeforeEach
    void startConnectedStore() {
        if (store != null) {
            return;
        }
        StoreNode node = new StoreNode(1, null);
        String token = node.issueCredential(Instant.now());
        node = storeNodes.save(node);

        STORE_DATABASE.start();
        // Command-line arguments, because default properties lose against application.yml (POS_DB_URL and others).
        store = new SpringApplicationBuilder(PosApplication.class)
                .profiles("store")
                .run("--" + TestcontainersConfiguration.OWN_DATABASE + "=true",
                        "--spring.datasource.url=" + STORE_DATABASE.getJdbcUrl(),
                        "--spring.datasource.username=" + STORE_DATABASE.getUsername(),
                        "--spring.datasource.password=" + STORE_DATABASE.getPassword(),
                        "--server.port=0",
                        "--pos.node.number=1",
                        "--pos.node.central-url=" + centralUrl(),
                        "--pos.sync.initial-delay=1h");
        storeJdbc().update("""
                INSERT INTO store_identity (store_node_id, node_number, branch_id, id_range_start, id_range_end,
                                            central_url, store_token, activated_at,
                                            created_at, created_by, updated_at, updated_by)
                VALUES (?, 1, NULL, ?, ?, ?, ?, now(), now(), 'test', now(), 'test')""",
                node.getId(), node.getIdRangeStart(), node.getIdRangeEnd(), centralUrl(), token);
    }

    @AfterAll
    static void stopStore() {
        if (store != null) {
            store.close();
        }
        STORE_DATABASE.stop();
    }

    @Test
    @DisplayName("Writes a central change to sync_change_log in the same transaction, and nothing when it rolls back")
    void centralChangeIsLoggedWithItsTransaction() {
        long kept = transactions.execute(status -> insertCategory("Kept " + UUID.randomUUID()));
        String rolledBackName = "Rolled back " + UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            insertCategory(rolledBackName);
            status.setRollbackOnly();
        });

        assertThat(central.queryForList("""
                SELECT operation FROM sync_change_log WHERE entity = 'category' AND entity_id = ?""",
                String.class, kept)).containsExactly("UPSERT");
        assertThat(central.queryForObject("SELECT count(*) FROM category WHERE name = ?", Long.class, rolledBackName))
                .isZero();
        assertThat(central.queryForObject("""
                SELECT count(*) FROM sync_change_log l
                WHERE l.entity = 'category' AND NOT EXISTS (SELECT 1 FROM category c WHERE c.id = l.entity_id)
                  AND l.operation = 'UPSERT'""", Long.class)).isZero();
    }

    @Test
    @DisplayName("The store loads the central data, then applies a new row, an update and a delete")
    void storeAppliesInsertsUpdatesAndDeletes() {
        long created = insertCategory("Created " + UUID.randomUUID());
        long deleted = insertCategory("Deleted " + UUID.randomUUID());
        syncStore();

        assertThat(storeCategoryName(created)).startsWith("Created ");
        assertThat(storeCategoryName(deleted)).startsWith("Deleted ");

        central.update("UPDATE category SET name = 'Renamed', updated_at = now() WHERE id = ?", created);
        central.update("DELETE FROM category WHERE id = ?", deleted);
        syncStore();

        assertThat(storeCategoryName(created)).isEqualTo("Renamed");
        assertThat(storeCategoryCount(deleted)).isZero();
        assertStoreIsUpToDate();
    }

    @Test
    @DisplayName("A bulk change made in one central transaction, larger than a page, reaches the store complete")
    void bulkChangeArrivesComplete() {
        String batch = "Bulk " + UUID.randomUUID().toString().substring(0, 8);
        int rows = 600;
        transactions.executeWithoutResult(status -> {
            for (int i = 0; i < rows; i++) {
                insertCategory(batch + " " + i);
            }
        });

        assertThat(central.queryForObject("""
                SELECT count(DISTINCT l.tx_id) FROM sync_change_log l JOIN category c ON c.id = l.entity_id
                WHERE l.entity = 'category' AND c.name LIKE ?""", Long.class, batch + "%")).isEqualTo(1L);

        syncStore();

        assertThat(storeJdbc().queryForObject("SELECT count(*) FROM category WHERE name LIKE ?", Long.class,
                batch + "%")).isEqualTo(rows);
        assertStoreIsUpToDate();
    }

    @Test
    @DisplayName("The store connection is marked as a store, so applying changes does not log them again there")
    void storeDoesNotLogTheChangesItApplies() {
        long created = insertCategory("Not logged twice " + UUID.randomUUID());
        syncStore();

        assertThat(storeCategoryCount(created)).isOne();
        assertThat(storeJdbc().queryForObject("""
                SELECT count(*) FROM sync_change_log WHERE entity = 'category' AND entity_id = ?""",
                Long.class, created)).isZero();
    }

    private long insertCategory(String name) {
        return central.queryForObject("""
                INSERT INTO category (name, created_at, created_by, updated_at, updated_by)
                VALUES (?, now(), 'test', now(), 'test') RETURNING id""", Long.class, name);
    }

    /** One sync cycle of the store, which must end without an error. */
    private void syncStore() {
        store.getBean(StoreReplicator.class).runCycle();
        List<Map<String, Object>> identity = storeJdbc().queryForList(
                "SELECT last_sync_error, snapshot_completed_at FROM store_identity");
        assertThat(identity).hasSize(1);
        assertThat(identity.getFirst().get("last_sync_error")).as("store sync error").isNull();
        assertThat(identity.getFirst().get("snapshot_completed_at")).isNotNull();
    }

    /** The store applied every finished change of the central node, and the central node knows it. */
    private void assertStoreIsUpToDate() {
        long latest = central.queryForObject("SELECT COALESCE(MAX(version), 0) FROM sync_change_log", Long.class);
        long applied = storeJdbc().queryForObject("SELECT last_applied_version FROM store_identity", Long.class);
        Long acknowledged = central.queryForObject(
                "SELECT last_download_version FROM store_node WHERE node_number = 1", Long.class);

        assertThat(applied).isEqualTo(latest);
        assertThat(acknowledged).isEqualTo(latest);
    }

    private String storeCategoryName(long id) {
        return storeJdbc().queryForObject("SELECT name FROM category WHERE id = ?", String.class, id);
    }

    private long storeCategoryCount(long id) {
        return storeJdbc().queryForObject("SELECT count(*) FROM category WHERE id = ?", Long.class, id);
    }

    private static JdbcTemplate storeJdbc() {
        return store.getBean(JdbcTemplate.class);
    }

    private String centralUrl() {
        return "http://localhost:" + centralPort;
    }
}
