package com.medinasystems.pos.security.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.security.LoginNotAllowedException;
import com.medinasystems.pos.security.LoginPolicy;
import com.medinasystems.pos.security.PasswordChangedEvent;
import com.medinasystems.pos.security.domain.AppUser;
import com.medinasystems.pos.security.infrastructure.AppUserRepository;
import com.medinasystems.pos.security.infrastructure.RefreshTokenRepository;
import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-16 (user lockout and passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-12T15:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String USERNAME = "admin";
    private static final long USER_ID = 7L;
    private static final String CURRENT_PASSWORD = "Current-Secret-123";
    private static final String WRONG_PASSWORD = "Wrong-Secret-789";
    private static final String NEW_PASSWORD = "New-Secret-456";
    private static final String TEN_CHARACTERS = "Abcdefg-90";
    private static final String NINE_CHARACTERS = "Short-Pw1";

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    @Mock
    private AppUserRepository users;
    @Mock
    private RefreshTokenRepository refreshTokens;
    @Mock
    private TokenService tokens;
    @Mock
    private LoginPolicy loginPolicy;
    @Mock
    private ApplicationEventPublisher events;

    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, refreshTokens, tokens, passwordEncoder, loginPolicy, CLOCK, events);
    }

    @Test
    @DisplayName("An unknown username is refused as invalid credentials without a policy check")
    void unknownUsernameIsRefused() {
        when(users.findByUsername("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login("nobody", WRONG_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
        verifyNoInteractions(loginPolicy);
    }

    @Test
    @DisplayName("Four wrong passwords do not lock the account, so the right one still signs in")
    void fourWrongPasswordsDoNotLock() {
        AppUser user = givenUser();
        stubTokenIssuance();

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> service.login(USERNAME, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        assertThat(service.login(USERNAME, CURRENT_PASSWORD).accessToken()).isNotNull();
        assertThat(user.isLocked(NOW)).isFalse();
    }

    @Test
    @DisplayName("The fifth wrong password locks the account, and the right password is then refused")
    void fifthWrongPasswordLocksAccount() {
        givenUser();

        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.login(USERNAME, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        assertThatThrownBy(() -> service.login(USERNAME, CURRENT_PASSWORD))
                .isInstanceOf(AccountLockedException.class);
        verifyNoInteractions(loginPolicy);
    }

    @Test
    @DisplayName("A successful login clears the failed attempts, so four more wrong passwords do not lock")
    void successfulLoginClearsFailedAttempts() {
        givenUser();
        stubTokenIssuance();

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> service.login(USERNAME, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
        service.login(USERNAME, CURRENT_PASSWORD);
        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> service.login(USERNAME, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        assertThat(service.login(USERNAME, CURRENT_PASSWORD).accessToken()).isNotNull();
    }

    @Test
    @DisplayName("An inactive user is refused with the right password and the failures are not counted")
    void inactiveUserIsRefusedAndNotCounted() {
        AppUser user = givenUser();
        user.update("Administrator", null, null, false, Set.of());

        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> service.login(USERNAME, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
        assertThatThrownBy(() -> service.login(USERNAME, CURRENT_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThat(user.isLocked(NOW)).isFalse();
        verifyNoInteractions(loginPolicy);
    }

    @Test
    @DisplayName("The branch policy is checked only after the password is right, and no token is issued when it refuses")
    void policyIsCheckedAfterPassword() {
        givenUser();
        doThrow(new LoginNotAllowedException("STORE_BRANCH_NOT_ALLOWED"))
                .when(loginPolicy).checkCanLogin(anyLong(), anySet());

        assertThatThrownBy(() -> service.login(USERNAME, WRONG_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
        verifyNoInteractions(loginPolicy);

        assertThatThrownBy(() -> service.login(USERNAME, CURRENT_PASSWORD))
                .isInstanceOf(LoginNotAllowedException.class);
        verify(refreshTokens, never()).save(any());
    }

    @Test
    @DisplayName("A login reports that the initial password must still be changed")
    void loginReportsMustChangePassword() {
        givenUser();
        stubTokenIssuance();

        TokenPair pair = service.login(USERNAME, CURRENT_PASSWORD);

        assertThat(pair.mustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("Changing the password with an unknown username is refused as invalid credentials")
    void changePasswordUnknownUserIsRefused() {
        when(users.findByUsername("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changePassword("nobody", CURRENT_PASSWORD, NEW_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("A wrong current password is rejected and the password and events stay unchanged")
    void wrongCurrentPasswordIsRejected() {
        AppUser user = givenUser();
        String hashBefore = user.getPasswordHash();

        assertThatThrownBy(() -> service.changePassword(USERNAME, WRONG_PASSWORD, NEW_PASSWORD))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_CURRENT_PASSWORD"));
        assertThat(user.getPasswordHash()).isEqualTo(hashBefore);
        verifyNoInteractions(events);
    }

    @Test
    @DisplayName("A new password of nine characters is rejected as too short")
    void nineCharacterPasswordIsTooShort() {
        AppUser user = givenUser();

        assertThatThrownBy(() -> service.changePassword(USERNAME, CURRENT_PASSWORD, NINE_CHARACTERS))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("password.too_short"));
        assertThat(user.isMustChangePassword()).isTrue();
    }

    @Test
    @DisplayName("A new password of exactly ten characters is accepted")
    void tenCharacterPasswordIsAccepted() {
        AppUser user = givenUser();

        service.changePassword(USERNAME, CURRENT_PASSWORD, TEN_CHARACTERS);

        assertThat(passwordEncoder.matches(TEN_CHARACTERS, user.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("The new password must be different from the current one")
    void newPasswordMustDifferFromCurrent() {
        givenUser();

        assertThatThrownBy(() -> service.changePassword(USERNAME, CURRENT_PASSWORD, CURRENT_PASSWORD))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("password.same_as_current"));
    }

    @Test
    @DisplayName("A successful change stores the new hash, clears the must-change flag and revokes the sessions")
    void successfulChangeClearsFlagAndRevokesSessions() {
        AppUser user = givenUser();
        assertThat(user.isMustChangePassword()).isTrue();

        service.changePassword(USERNAME, CURRENT_PASSWORD, NEW_PASSWORD);

        assertThat(passwordEncoder.matches(NEW_PASSWORD, user.getPasswordHash())).isTrue();
        assertThat(user.isMustChangePassword()).isFalse();
        assertThat(user.getPasswordChangedAt()).isEqualTo(NOW);
        verify(refreshTokens).revokeAllForUser(user, NOW);
    }

    @Test
    @DisplayName("A successful change publishes an event with the user id and the new hash, but not the password")
    void successfulChangePublishesEvent() {
        AppUser user = givenUser();

        service.changePassword(USERNAME, CURRENT_PASSWORD, NEW_PASSWORD);

        ArgumentCaptor<PasswordChangedEvent> captor = ArgumentCaptor.forClass(PasswordChangedEvent.class);
        verify(events).publishEvent(captor.capture());
        PasswordChangedEvent event = captor.getValue();
        assertThat(event.userId()).isEqualTo(USER_ID);
        assertThat(event.passwordHash()).isEqualTo(user.getPasswordHash());
        assertThat(event.changedAt()).isEqualTo(NOW);
        assertThat(event.toString()).doesNotContain(user.getPasswordHash());
    }

    private AppUser givenUser() {
        AppUser user = new AppUser(USERNAME, passwordEncoder.encode(CURRENT_PASSWORD), "Administrator",
                NOW.minus(Duration.ofDays(1)));
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(users.findByUsername(USERNAME)).thenReturn(Optional.of(user));
        return user;
    }

    private void stubTokenIssuance() {
        when(tokens.createAccessToken(any(AppUser.class), any(Instant.class))).thenReturn("Access-Token-Value");
        when(tokens.newRefreshToken()).thenReturn("Refresh-Token-Value");
        when(tokens.refreshTokenTtl()).thenReturn(Duration.ofDays(7));
    }
}
