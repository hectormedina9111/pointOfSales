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

import com.medinasystems.pos.TestcontainersConfiguration;

/**
 * Covers IT-01 (migrations) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas", with the central
 * profile: Flyway builds the whole schema on an empty PostgreSQL database.
 *
 * <p>This test reads the database catalog (tables, sequences, connection settings) with SQL on purpose: the schema itself
 * is what it checks, and no service of the system describes it.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("central")
class CentralMigrationsIT {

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
    @DisplayName("Caps the central id sequences at the end of the central range")
    void capsCentralSequences() {
        Long max = jdbc.queryForObject("SELECT max_value FROM pg_sequences WHERE sequencename = ?", Long.class,
                jdbc.queryForObject("SELECT split_part(pg_get_serial_sequence('product', 'id'), '.', 2)",
                        String.class));

        assertThat(max).isEqualTo(999_999_999L);
    }

    @Test
    @DisplayName("Does not mark the central connection as a store, so its master data changes reach sync_change_log")
    void centralConnectionIsNotMarkedAsStore() {
        String role = jdbc.queryForObject("SELECT current_setting('pos.node_role', true)", String.class);

        assertThat(role).isNotEqualTo("store");
    }
}
