package com.medinasystems.pos.shared.migration;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import com.medinasystems.pos.TestcontainersConfiguration;

/**
 * Covers IT-01 (migrations) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas", with the store
 * profile: Flyway builds the same schema on an empty PostgreSQL database. The store is not connected to a central node,
 * and the sync jobs are delayed so they do not run during the test.
 *
 * <p>Like CentralMigrationsIT, it reads the database catalog with SQL on purpose: the schema is what it checks.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("store")
@TestPropertySource(properties = {
        "pos.node.number=1",
        "pos.node.central-url=http://central.invalid:8080",
        "pos.sync.initial-delay=1h"
})
class StoreMigrationsIT {

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("Applies every migration file, in order and successfully, on an empty database")
    void appliesEveryMigration() throws Exception {
        MigrationAssertions.assertEveryMigrationApplied(flyway);
    }

    @Test
    @DisplayName("Creates the tables of every module")
    void createsModuleTables() {
        MigrationAssertions.assertModuleTablesExist(jdbc);
    }

    @Test
    @DisplayName("Marks every store connection so the sync_change_log triggers do not record its changes")
    void storeConnectionIsMarked() {
        String role = jdbc.queryForObject("SELECT current_setting('pos.node_role', true)", String.class);

        assertThat(role).isEqualTo("store");
    }
}
