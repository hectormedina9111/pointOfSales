package com.medinasystems.pos.shared.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Checks shared by the IT-01 tests of both profiles: every migration file was applied, in order, and the schema has the
 * tables of every module. The context itself starts with {@code ddl-auto: validate}, so a started context also proves
 * that every entity matches its table.
 */
final class MigrationAssertions {

    /** One table per module, so a module whose migrations did not run is noticed. */
    static final List<String> MODULE_TABLES = List.of(
            "app_user", "privilege", "role", "refresh_token",
            "company", "branch", "country",
            "product", "category", "tax", "unit_of_measure",
            "price_list",
            "customer",
            "sale", "sale_line", "payment", "credit_note",
            "cash_session",
            "inventory_item", "product_serial", "inventory_transfer",
            "sync_change_log", "store_node", "store_connection_request",
            "audit_log");

    private MigrationAssertions() {
    }

    /** The migration files on the classpath, as Flyway versions ("1", "2", ...). */
    static List<String> migrationFileVersions() throws IOException {
        Resource[] files = new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/V*__*.sql");
        return Arrays.stream(files)
                .map(Resource::getFilename)
                .map(name -> name.substring(1, name.indexOf("__")).replace('_', '.'))
                .toList();
    }

    static void assertEveryMigrationApplied(Flyway flyway) throws IOException {
        MigrationInfo[] applied = flyway.info().applied();
        List<String> files = migrationFileVersions();

        assertThat(files).isNotEmpty();
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(applied).allSatisfy(info -> assertThat(info.getState()).isEqualTo(MigrationState.SUCCESS));
        assertThat(Arrays.stream(applied).map(info -> info.getVersion().getVersion()).toList())
                .containsExactlyInAnyOrderElementsOf(files);
        assertThat(flyway.info().current().getVersion().getVersion())
                .isEqualTo(files.stream().max(MigrationAssertions::compareVersions).orElseThrow());
    }

    static void assertModuleTablesExist(JdbcTemplate jdbc) {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);

        assertThat(tables).containsAll(MODULE_TABLES);
    }

    private static int compareVersions(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? Integer.parseInt(a[i]) : 0;
            int y = i < b.length ? Integer.parseInt(b[i]) : 0;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }
}
