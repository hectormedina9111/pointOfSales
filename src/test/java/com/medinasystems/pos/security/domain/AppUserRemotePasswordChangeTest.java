package com.medinasystems.pos.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-12 (replicated passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class AppUserRemotePasswordChangeTest {

    private static final String STORED_HASH = "$2a$10$fakehashA";
    private static final String OLDER_HASH = "$2a$10$fakehashB";
    private static final String NEWER_HASH = "$2a$10$fakehashC";
    private static final Instant OLDER = Instant.parse("2026-12-09T10:00:00Z");
    private static final Instant STORED = Instant.parse("2026-12-10T10:00:00Z");
    private static final Instant NEWER = Instant.parse("2026-12-11T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    private static AppUser userChangedAt(Instant changedAt) {
        return new AppUser("test.user", STORED_HASH, "Test User", changedAt);
    }

    @Test
    @DisplayName("Replaces the hash and the timestamp when the remote change is newer than the stored one")
    void newerChangeReplacesHash() {
        AppUser user = userChangedAt(STORED);

        boolean applied = user.applyRemotePasswordChange(NEWER_HASH, NEWER);

        assertThat(applied).isTrue();
        assertThat(user.getPasswordHash()).isEqualTo(NEWER_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(NEWER);
    }

    @Test
    @DisplayName("Ignores an older remote change: the hash and the timestamp stay as they are")
    void olderChangeIsIgnored() {
        AppUser user = userChangedAt(STORED);

        boolean applied = user.applyRemotePasswordChange(OLDER_HASH, OLDER);

        assertThat(applied).isFalse();
        assertThat(user.getPasswordHash()).isEqualTo(STORED_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(STORED);
    }

    @Test
    @DisplayName("Keeps the newer change when the older one arrives after it")
    void olderChangeArrivingAfterNewerLeavesNewerHash() {
        AppUser user = userChangedAt(STORED);

        user.applyRemotePasswordChange(NEWER_HASH, NEWER);
        boolean olderApplied = user.applyRemotePasswordChange(OLDER_HASH, OLDER);

        assertThat(olderApplied).isFalse();
        assertThat(user.getPasswordHash()).isEqualTo(NEWER_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(NEWER);
    }

    @Test
    @DisplayName("Replaces an older stored change when the newer one arrives last")
    void newerChangeArrivingLastReplacesOlderHash() {
        AppUser user = userChangedAt(OLDER);

        user.applyRemotePasswordChange(STORED_HASH, STORED);
        boolean newerApplied = user.applyRemotePasswordChange(NEWER_HASH, NEWER);

        assertThat(newerApplied).isTrue();
        assertThat(user.getPasswordHash()).isEqualTo(NEWER_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(NEWER);
    }

    @Test
    @DisplayName("Ignores a remote change with the same timestamp as the stored one")
    void equalTimestampIsIgnored() {
        AppUser user = userChangedAt(STORED);

        boolean applied = user.applyRemotePasswordChange(OLDER_HASH, STORED);

        assertThat(applied).isFalse();
        assertThat(user.getPasswordHash()).isEqualTo(STORED_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(STORED);
    }

    @Test
    @DisplayName("Applies a remote change when no password change was ever stored")
    void appliesWhenNoStoredChangeExists() {
        AppUser user = userChangedAt(null);

        boolean applied = user.applyRemotePasswordChange(NEWER_HASH, OLDER);

        assertThat(applied).isTrue();
        assertThat(user.getPasswordHash()).isEqualTo(NEWER_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(OLDER);
    }

    @Test
    @DisplayName("An applied remote change clears the must-change-password flag")
    void appliedChangeClearsMustChangePassword() {
        AppUser user = userChangedAt(STORED);
        assertThat(user.isMustChangePassword()).isTrue();

        user.applyRemotePasswordChange(NEWER_HASH, NEWER);

        assertThat(user.isMustChangePassword()).isFalse();
    }

    @Test
    @DisplayName("An ignored remote change leaves the must-change-password flag as it was")
    void ignoredChangeKeepsMustChangePassword() {
        AppUser user = userChangedAt(STORED);

        user.applyRemotePasswordChange(OLDER_HASH, OLDER);

        assertThat(user.isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("An applied remote change resets the failed attempts and the lock")
    void appliedChangeUnlocksAndResetsFailedAttempts() {
        AppUser user = userChangedAt(STORED);
        lockUser(user);
        assertThat(user.isLocked(NOW)).isTrue();

        user.applyRemotePasswordChange(NEWER_HASH, NEWER);

        assertThat(user.isLocked(NOW)).isFalse();
        recordFailedLogins(user, 4);
        assertThat(user.isLocked(NOW)).isFalse();
    }

    @Test
    @DisplayName("An ignored remote change does not unlock the account")
    void ignoredChangeKeepsLock() {
        AppUser user = userChangedAt(STORED);
        lockUser(user);

        user.applyRemotePasswordChange(OLDER_HASH, OLDER);

        assertThat(user.isLocked(NOW)).isTrue();
    }

    private static void lockUser(AppUser user) {
        recordFailedLogins(user, 5);
    }

    private static void recordFailedLogins(AppUser user, int times) {
        for (int i = 0; i < times; i++) {
            user.recordFailedLogin(NOW);
        }
    }
}
