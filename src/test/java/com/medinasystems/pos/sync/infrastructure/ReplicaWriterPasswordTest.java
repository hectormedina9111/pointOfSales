package com.medinasystems.pos.sync.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import com.medinasystems.pos.sync.domain.SyncTable;

/**
 * Covers UT-12 (replicated passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 *
 * <p>The rule lives in SQL: the replicated app_user row keeps the local password columns when the incoming change is
 * older. These tests check the generated statement, because the database itself is not available to unit tests.
 */
@ExtendWith(MockitoExtension.class)
class ReplicaWriterPasswordTest {

    private static final List<String> APP_USER_COLUMNS = List.of("id", "username", "password_hash",
            "must_change_password", "password_changed_at", "full_name");
    private static final String ROW_JSON = "{\"id\":7,\"username\":\"test.user\",\"password_hash\":\"$2a$10$fakehashC\"}";
    private static final String NOT_OLDER = "EXCLUDED.password_changed_at IS NULL"
            + " OR app_user.password_changed_at IS NULL"
            + " OR EXCLUDED.password_changed_at >= app_user.password_changed_at";

    @Mock
    private JdbcTemplate jdbc;
    @Mock
    private StoreIdentityRepository identities;

    private ReplicaWriter writer;

    @BeforeEach
    void setUp() {
        writer = new ReplicaWriter(jdbc, identities);
        when(jdbc.queryForList(anyString(), eq(String.class), eq("app_user"))).thenReturn(APP_USER_COLUMNS);
    }

    @Test
    @DisplayName("Replicated password columns keep the local value unless the incoming change is not older")
    void passwordColumnsUseLastWriteWins() {
        String sql = upsertedSql();

        assertThat(sql).contains("\"password_hash\" = CASE WHEN " + NOT_OLDER
                + " THEN EXCLUDED.\"password_hash\" ELSE app_user.\"password_hash\" END");
        assertThat(sql).contains("\"password_changed_at\" = CASE WHEN " + NOT_OLDER
                + " THEN EXCLUDED.\"password_changed_at\" ELSE app_user.\"password_changed_at\" END");
        assertThat(sql).contains("\"must_change_password\" = CASE WHEN " + NOT_OLDER
                + " THEN EXCLUDED.\"must_change_password\" ELSE app_user.\"must_change_password\" END");
    }

    @Test
    @DisplayName("Replicated columns that are not passwords always take the incoming value")
    void nonPasswordColumnsAlwaysUpdate() {
        String sql = upsertedSql();

        assertThat(sql).contains("\"full_name\" = EXCLUDED.\"full_name\"");
        assertThat(sql).doesNotContain("\"full_name\" = CASE");
    }

    @Test
    @DisplayName("A replicated password with the same timestamp as the local one is written (>= in the statement)")
    void equalTimestampIsWrittenByStatement() {
        String sql = upsertedSql();

        assertThat(sql).contains("EXCLUDED.password_changed_at >= app_user.password_changed_at");
        assertThat(sql).doesNotContain("EXCLUDED.password_changed_at > app_user.password_changed_at");
    }

    @Test
    @DisplayName("The app_user row is upserted on id, so an existing user is updated in place")
    void upsertConflictsOnId() {
        String sql = upsertedSql();

        assertThat(sql).startsWith("INSERT INTO app_user (");
        assertThat(sql).contains("ON CONFLICT (id) DO UPDATE SET");
    }

    private String upsertedSql() {
        writer.applySnapshotPage(SyncTable.main("app_user"), List.of(ROW_JSON));
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), any(Object.class));
        return sql.getValue();
    }
}
