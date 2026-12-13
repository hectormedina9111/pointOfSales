package com.medinasystems.pos.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-16 (user lockout and passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class RefreshTokenTest {

    private static final Instant ISSUED_AT = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant EXPIRES_AT = ISSUED_AT.plus(Duration.ofDays(7));
    private static final String TOKEN_HASH = "a".repeat(64);

    @Test
    @DisplayName("A new refresh token is active before its expiry")
    void newTokenIsActiveBeforeExpiry() {
        RefreshToken token = newToken();

        assertThat(token.isActive(ISSUED_AT)).isTrue();
        assertThat(token.isActive(EXPIRES_AT.minusSeconds(1))).isTrue();
    }

    @Test
    @DisplayName("A refresh token is no longer active at the exact expiry instant")
    void tokenIsInactiveAtExpiry() {
        RefreshToken token = newToken();

        assertThat(token.isActive(EXPIRES_AT)).isFalse();
    }

    @Test
    @DisplayName("A refresh token is inactive after its expiry")
    void tokenIsInactiveAfterExpiry() {
        RefreshToken token = newToken();

        assertThat(token.isActive(EXPIRES_AT.plus(Duration.ofHours(1)))).isFalse();
    }

    @Test
    @DisplayName("Revoking a refresh token makes it inactive before its expiry")
    void revokedTokenIsInactive() {
        RefreshToken token = newToken();
        Instant revokedAt = ISSUED_AT.plus(Duration.ofHours(2));

        token.revoke(revokedAt);

        assertThat(token.isActive(revokedAt)).isFalse();
        assertThat(token.isActive(ISSUED_AT)).isFalse();
    }

    @Test
    @DisplayName("Revoking a refresh token twice keeps it inactive")
    void revokingTwiceKeepsTokenInactive() {
        RefreshToken token = newToken();
        token.revoke(ISSUED_AT.plus(Duration.ofHours(2)));

        token.revoke(ISSUED_AT.plus(Duration.ofHours(3)));

        assertThat(token.isActive(ISSUED_AT.plus(Duration.ofHours(4)))).isFalse();
    }

    @Test
    @DisplayName("The token belongs to the user it was issued for")
    void tokenKeepsItsUser() {
        AppUser user = new AppUser("cashier1", "hash-initial", "Cashier One", ISSUED_AT);
        RefreshToken token = new RefreshToken(user, TOKEN_HASH, EXPIRES_AT);

        assertThat(token.getUser()).isSameAs(user);
    }

    private static RefreshToken newToken() {
        AppUser user = new AppUser("cashier1", "hash-initial", "Cashier One", ISSUED_AT);
        return new RefreshToken(user, TOKEN_HASH, EXPIRES_AT);
    }
}
