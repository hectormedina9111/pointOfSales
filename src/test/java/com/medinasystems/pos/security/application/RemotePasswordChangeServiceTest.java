package com.medinasystems.pos.security.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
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

import com.medinasystems.pos.security.RemotePasswordResult;
import com.medinasystems.pos.security.domain.AppUser;
import com.medinasystems.pos.security.infrastructure.AppUserRepository;
import com.medinasystems.pos.security.infrastructure.RefreshTokenRepository;
import com.medinasystems.pos.shared.AuditEvent;

/**
 * Covers UT-12 (replicated passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class RemotePasswordChangeServiceTest {

    private static final long USER_ID = 7L;
    private static final long BRANCH_ID = 10L;
    private static final long OTHER_BRANCH_ID = 11L;
    private static final String STORED_HASH = "$2a$10$fakehashA";
    private static final String OLDER_HASH = "$2a$10$fakehashB";
    private static final String NEWER_HASH = "$2a$10$fakehashC";
    private static final Instant OLDER = Instant.parse("2026-12-09T10:00:00Z");
    private static final Instant STORED = Instant.parse("2026-12-10T10:00:00Z");
    private static final Instant NEWER = Instant.parse("2026-12-11T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    @Mock
    private AppUserRepository users;
    @Mock
    private RefreshTokenRepository refreshTokens;
    @Mock
    private ApplicationEventPublisher events;

    private RemotePasswordChangeService service;
    private AppUser user;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new RemotePasswordChangeService(users, refreshTokens, clock, events);
        user = new AppUser("test.user", STORED_HASH, "Test User", STORED);
        user.assignBranches(Set.of(BRANCH_ID));
    }

    @Test
    @DisplayName("A newer store change is applied, sessions are revoked and the change is audited")
    void newerChangeIsApplied() {
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));

        RemotePasswordResult result = service.apply(USER_ID, NEWER_HASH, NEWER, BRANCH_ID);

        assertThat(result).isEqualTo(RemotePasswordResult.APPLIED);
        assertThat(user.getPasswordHash()).isEqualTo(NEWER_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(NEWER);
        verify(refreshTokens).revokeAllForUser(user, NOW);
        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(
                new AuditEvent("PASSWORD_CHANGED_AT_STORE", "app_user", USER_ID, null, null));
    }

    @Test
    @DisplayName("An older store change returns STALE, keeps the stored hash and changes nothing else")
    void olderChangeIsStale() {
        user.applyRemotePasswordChange(NEWER_HASH, NEWER);
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));

        RemotePasswordResult result = service.apply(USER_ID, OLDER_HASH, OLDER, BRANCH_ID);

        assertThat(result).isEqualTo(RemotePasswordResult.STALE);
        assertThat(user.getPasswordHash()).isEqualTo(NEWER_HASH);
        assertThat(user.getPasswordChangedAt()).isEqualTo(NEWER);
        verifyNoInteractions(refreshTokens, events);
    }

    @Test
    @DisplayName("A store change with the same timestamp as the stored one returns STALE")
    void equalTimestampIsStale() {
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));

        RemotePasswordResult result = service.apply(USER_ID, OLDER_HASH, STORED, BRANCH_ID);

        assertThat(result).isEqualTo(RemotePasswordResult.STALE);
        assertThat(user.getPasswordHash()).isEqualTo(STORED_HASH);
        verifyNoInteractions(refreshTokens, events);
    }

    @Test
    @DisplayName("An unknown user returns USER_NOT_FOUND and nothing is revoked or audited")
    void unknownUserIsNotFound() {
        when(users.findById(USER_ID)).thenReturn(Optional.empty());

        RemotePasswordResult result = service.apply(USER_ID, NEWER_HASH, NEWER, BRANCH_ID);

        assertThat(result).isEqualTo(RemotePasswordResult.USER_NOT_FOUND);
        verifyNoInteractions(refreshTokens, events);
    }

    @Test
    @DisplayName("A user not assigned to the store branch returns BRANCH_NOT_ALLOWED and the hash stays")
    void userOutsideBranchIsNotAllowed() {
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));

        RemotePasswordResult result = service.apply(USER_ID, NEWER_HASH, NEWER, OTHER_BRANCH_ID);

        assertThat(result).isEqualTo(RemotePasswordResult.BRANCH_NOT_ALLOWED);
        assertThat(user.getPasswordHash()).isEqualTo(STORED_HASH);
        verifyNoInteractions(refreshTokens, events);
    }

    @Test
    @DisplayName("A newer change applied to a user without a stored change is applied")
    void changeAppliedWhenNothingStored() {
        AppUser fresh = new AppUser("fresh.user", STORED_HASH, "Fresh User", null);
        fresh.assignBranches(Set.of(BRANCH_ID));
        when(users.findById(USER_ID)).thenReturn(Optional.of(fresh));

        RemotePasswordResult result = service.apply(USER_ID, NEWER_HASH, OLDER, BRANCH_ID);

        assertThat(result).isEqualTo(RemotePasswordResult.APPLIED);
        assertThat(fresh.getPasswordHash()).isEqualTo(NEWER_HASH);
    }
}
