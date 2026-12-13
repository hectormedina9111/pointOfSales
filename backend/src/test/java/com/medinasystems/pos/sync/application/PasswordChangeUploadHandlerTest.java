package com.medinasystems.pos.sync.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.medinasystems.pos.security.RemotePasswordChanges;
import com.medinasystems.pos.security.RemotePasswordResult;
import com.medinasystems.pos.sync.UploadOutcome;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Covers UT-12 (replicated passwords) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class PasswordChangeUploadHandlerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final long STORE_NODE_ID = 1_000_000_000L;
    private static final long BRANCH_ID = 10L;
    private static final long USER_ID = 7L;
    private static final String HASH = "$2a$10$fakehashB";
    private static final String CHANGED_AT = "2026-12-10T10:00:00Z";

    @Mock
    private RemotePasswordChanges passwords;

    private PasswordChangeUploadHandler handler;

    @BeforeEach
    void setUp() {
        handler = new PasswordChangeUploadHandler(passwords);
    }

    @Test
    @DisplayName("A stale store change is accepted with the STALE code, so the store does not resend it")
    void staleChangeIsAcceptedWithStaleCode() {
        when(passwords.apply(USER_ID, HASH, Instant.parse(CHANGED_AT), BRANCH_ID))
                .thenReturn(RemotePasswordResult.STALE);

        UploadOutcome outcome = handler.apply(STORE_NODE_ID, BRANCH_ID, payload(USER_ID, HASH, CHANGED_AT));

        assertThat(outcome).isEqualTo(UploadOutcome.accepted("STALE"));
    }

    @Test
    @DisplayName("An applied store change is accepted without a code")
    void appliedChangeIsAccepted() {
        when(passwords.apply(USER_ID, HASH, Instant.parse(CHANGED_AT), BRANCH_ID))
                .thenReturn(RemotePasswordResult.APPLIED);

        UploadOutcome outcome = handler.apply(STORE_NODE_ID, BRANCH_ID, payload(USER_ID, HASH, CHANGED_AT));

        assertThat(outcome).isEqualTo(UploadOutcome.accepted());
    }

    @Test
    @DisplayName("A change for an unknown user is rejected with USER_NOT_FOUND")
    void unknownUserIsRejected() {
        when(passwords.apply(USER_ID, HASH, Instant.parse(CHANGED_AT), BRANCH_ID))
                .thenReturn(RemotePasswordResult.USER_NOT_FOUND);

        UploadOutcome outcome = handler.apply(STORE_NODE_ID, BRANCH_ID, payload(USER_ID, HASH, CHANGED_AT));

        assertThat(outcome).isEqualTo(UploadOutcome.rejected("USER_NOT_FOUND"));
    }

    @Test
    @DisplayName("A store without a branch is rejected and no password is touched")
    void storeWithoutBranchIsRejected() {
        UploadOutcome outcome = handler.apply(STORE_NODE_ID, null, payload(USER_ID, HASH, CHANGED_AT));

        assertThat(outcome).isEqualTo(UploadOutcome.rejected("BRANCH_NOT_ALLOWED"));
        verifyNoInteractions(passwords);
    }

    @Test
    @DisplayName("A payload without the password hash is rejected as INVALID_PAYLOAD")
    void payloadWithoutHashIsRejected() {
        String json = "{\"userId\":" + USER_ID + ",\"changedAt\":\"" + CHANGED_AT + "\"}";

        UploadOutcome outcome = handler.apply(STORE_NODE_ID, BRANCH_ID, JSON.readTree(json));

        assertThat(outcome).isEqualTo(UploadOutcome.rejected("INVALID_PAYLOAD"));
        verifyNoInteractions(passwords);
    }

    private static JsonNode payload(long userId, String hash, String changedAt) {
        return JSON.readTree("{\"userId\":" + userId + ",\"passwordHash\":\"" + hash + "\",\"changedAt\":\""
                + changedAt + "\"}");
    }
}
