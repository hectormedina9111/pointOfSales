package com.medinasystems.pos.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-16 (user lockout and passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class AppUserTest {

    private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant ONE_MINUTE_LATER = NOW.plus(Duration.ofMinutes(1));
    private static final Instant LOCK_END = NOW.plus(Duration.ofMinutes(15));
    private static final String INITIAL_HASH = "hash-initial";

    @Test
    @DisplayName("A new user is not locked and has no failed attempts")
    void newUserIsNotLocked() {
        AppUser user = newUser();

        assertThat(user.isLocked(NOW)).isFalse();
    }

    @Test
    @DisplayName("Four failed logins do not lock the account")
    void fourFailedLoginsDoNotLock() {
        AppUser user = newUser();

        failTimes(user, 4, NOW);

        assertThat(user.isLocked(NOW)).isFalse();
    }

    @Test
    @DisplayName("The fifth failed login locks the account for fifteen minutes")
    void fifthFailedLoginLocksForFifteenMinutes() {
        AppUser user = newUser();

        failTimes(user, 5, NOW);

        assertThat(user.isLocked(NOW)).isTrue();
        assertThat(user.isLocked(LOCK_END.minusSeconds(1))).isTrue();
        assertThat(user.isLocked(LOCK_END)).isFalse();
    }

    @Test
    @DisplayName("A failed login during the lock extends it from that moment")
    void failedLoginDuringLockExtendsLock() {
        AppUser user = newUser();
        failTimes(user, 5, NOW);

        user.recordFailedLogin(ONE_MINUTE_LATER);

        assertThat(user.isLocked(LOCK_END.plusSeconds(30))).isTrue();
        assertThat(user.isLocked(ONE_MINUTE_LATER.plus(Duration.ofMinutes(15)))).isFalse();
    }

    @Test
    @DisplayName("After the lock expires the failed attempts start again from zero")
    void failedAttemptsRestartAfterLockExpires() {
        AppUser user = newUser();
        failTimes(user, 5, NOW);

        failTimes(user, 4, LOCK_END);

        assertThat(user.isLocked(LOCK_END)).isFalse();

        user.recordFailedLogin(LOCK_END);

        assertThat(user.isLocked(LOCK_END)).isTrue();
    }

    @Test
    @DisplayName("A successful login clears the failed attempts, so four more failures do not lock")
    void successfulLoginClearsFailedAttempts() {
        AppUser user = newUser();
        failTimes(user, 4, NOW);

        user.recordSuccessfulLogin(NOW);
        failTimes(user, 4, NOW);

        assertThat(user.isLocked(NOW)).isFalse();
    }

    @Test
    @DisplayName("A successful login clears an active lock")
    void successfulLoginClearsActiveLock() {
        AppUser user = newUser();
        failTimes(user, 5, NOW);

        user.recordSuccessfulLogin(ONE_MINUTE_LATER);

        assertThat(user.isLocked(ONE_MINUTE_LATER)).isFalse();
    }

    @Test
    @DisplayName("A new user must change the initial password at the first sign-in")
    void newUserMustChangePassword() {
        AppUser user = newUser();

        assertThat(user.isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("Changing the password stores the new hash, clears the flag and records the change time")
    void changePasswordClearsMustChangeFlag() {
        AppUser user = newUser();

        user.changePassword("hash-new", ONE_MINUTE_LATER);

        assertThat(user.getPasswordHash()).isEqualTo("hash-new");
        assertThat(user.isMustChangePassword()).isFalse();
        assertThat(user.getPasswordChangedAt()).isEqualTo(ONE_MINUTE_LATER);
    }

    @Test
    @DisplayName("An administrator reset sets the password, requires a change again and clears the lock")
    void resetPasswordRequiresChangeAndClearsLock() {
        AppUser user = newUser();
        failTimes(user, 5, NOW);

        user.resetPassword("hash-temporary", ONE_MINUTE_LATER);

        assertThat(user.getPasswordHash()).isEqualTo("hash-temporary");
        assertThat(user.isMustChangePassword()).isTrue();
        assertThat(user.isLocked(ONE_MINUTE_LATER)).isFalse();
    }

    @Test
    @DisplayName("An administrator reset also restarts the failed attempts")
    void resetPasswordRestartsFailedAttempts() {
        AppUser user = newUser();
        failTimes(user, 4, NOW);

        user.resetPassword("hash-temporary", ONE_MINUTE_LATER);
        failTimes(user, 4, ONE_MINUTE_LATER);

        assertThat(user.isLocked(ONE_MINUTE_LATER)).isFalse();
    }

    @Test
    @DisplayName("A newer remote password change replaces the password, clears the flag and the lock")
    void newerRemoteChangeIsApplied() {
        AppUser user = newUser();
        failTimes(user, 5, NOW);

        boolean applied = user.applyRemotePasswordChange("hash-remote", ONE_MINUTE_LATER);

        assertThat(applied).isTrue();
        assertThat(user.getPasswordHash()).isEqualTo("hash-remote");
        assertThat(user.isMustChangePassword()).isFalse();
        assertThat(user.getPasswordChangedAt()).isEqualTo(ONE_MINUTE_LATER);
        assertThat(user.isLocked(ONE_MINUTE_LATER)).isFalse();
    }

    @Test
    @DisplayName("A remote password change older than the stored one is ignored and keeps the lock")
    void olderRemoteChangeIsIgnored() {
        AppUser user = newUser();
        failTimes(user, 5, NOW);

        boolean applied = user.applyRemotePasswordChange("hash-remote", NOW.minusSeconds(1));

        assertThat(applied).isFalse();
        assertThat(user.getPasswordHash()).isEqualTo(INITIAL_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(NOW);
        assertThat(user.isLocked(NOW)).isTrue();
    }

    @Test
    @DisplayName("A remote password change with the same time as the stored one is ignored")
    void sameTimeRemoteChangeIsIgnored() {
        AppUser user = newUser();

        boolean applied = user.applyRemotePasswordChange("hash-remote", NOW);

        assertThat(applied).isFalse();
        assertThat(user.getPasswordHash()).isEqualTo(INITIAL_HASH);
    }

    @Test
    @DisplayName("A remote password change is applied when the user has no stored change time")
    void remoteChangeAppliedWithoutStoredTime() {
        AppUser user = new AppUser("cashier2", INITIAL_HASH, "Cashier Two", null);

        boolean applied = user.applyRemotePasswordChange("hash-remote", NOW);

        assertThat(applied).isTrue();
        assertThat(user.getPasswordChangedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Update stores the profile data, the external code and the active flag; the username stays")
    void updateStoresProfileData() {
        AppUser user = newUser();

        user.update("Cashier One Updated", "cashier1@example.test", "ERP-0042", false, Set.of());

        assertThat(user.getUsername()).isEqualTo("cashier1");
        assertThat(user.getFullName()).isEqualTo("Cashier One Updated");
        assertThat(user.getEmail()).isEqualTo("cashier1@example.test");
        assertThat(user.getExternalCode()).isEqualTo("ERP-0042");
        assertThat(user.isActive()).isFalse();
    }

    @Test
    @DisplayName("A new user is active and an update without external code leaves it empty")
    void newUserIsActiveWithoutExternalCode() {
        AppUser user = newUser();

        assertThat(user.isActive()).isTrue();
        assertThat(user.getExternalCode()).isNull();
        assertThat(user.getEmail()).isNull();
    }

    @Test
    @DisplayName("Update replaces the roles of the user instead of adding to them")
    void updateReplacesRoles() {
        AppUser user = newUser();
        Role cashier = new Role("CASHIER", "Cashier", null);
        Role manager = new Role("MANAGER", "Manager", null);
        user.update("Cashier One", null, null, true, Set.of(cashier));

        user.update("Cashier One", null, null, true, Set.of(manager));

        assertThat(user.getRoles()).containsExactly(manager);
    }

    @Test
    @DisplayName("A user without branches sees none")
    void userWithoutBranchesSeesNone() {
        AppUser user = newUser();

        assertThat(user.getBranchIds()).isEmpty();
        assertThat(user.hasBranch(1L)).isFalse();
    }

    @Test
    @DisplayName("Assigning branches replaces the previous ones")
    void assignBranchesReplacesPrevious() {
        AppUser user = newUser();
        user.assignBranches(Set.of(1L, 2L));

        user.assignBranches(Set.of(3L));

        assertThat(user.hasBranch(1L)).isFalse();
        assertThat(user.hasBranch(3L)).isTrue();
        assertThat(user.getBranchIds()).containsExactly(3L);
    }

    private static AppUser newUser() {
        return new AppUser("cashier1", INITIAL_HASH, "Cashier One", NOW);
    }

    private static void failTimes(AppUser user, int times, Instant at) {
        for (int i = 0; i < times; i++) {
            user.recordFailedLogin(at);
        }
    }
}
