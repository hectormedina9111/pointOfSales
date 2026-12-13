package com.medinasystems.pos.sync.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-17 (store and connection request lifecycle) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class StoreTokensTest {

    private static final String VERIFICATION_CODE_PATTERN = "[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{6}";
    private static final String BASE64URL_43 = "[A-Za-z0-9_-]{43}";
    private static final String BASE64URL_48 = "[A-Za-z0-9_-]{48}";
    private static final String LOWER_HEX_64 = "[0-9a-f]{64}";
    private static final int SAMPLES = 200;

    @Test
    @DisplayName("A verification code is six characters from the 31-character alphabet")
    void verificationCodeHasSixCharactersFromAlphabet() {
        for (int i = 0; i < SAMPLES; i++) {
            assertThat(StoreTokens.newVerificationCode()).matches(VERIFICATION_CODE_PATTERN);
        }
    }

    @Test
    @DisplayName("A verification code never uses the look-alikes I, L, O, 0 or 1")
    void verificationCodeHasNoLookAlikes() {
        for (int i = 0; i < SAMPLES; i++) {
            assertThat(StoreTokens.newVerificationCode()).doesNotMatch(".*[ILO01].*");
        }
    }

    @Test
    @DisplayName("Verification codes are different from each other")
    void verificationCodesVary() {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < SAMPLES; i++) {
            codes.add(StoreTokens.newVerificationCode());
        }

        assertThat(codes).hasSizeGreaterThan(SAMPLES - 10);
    }

    @Test
    @DisplayName("A request key is 48 base64url characters without padding")
    void requestKeyIs48Base64UrlCharacters() {
        for (int i = 0; i < 20; i++) {
            assertThat(StoreTokens.newRequestKey()).matches(BASE64URL_48);
        }
    }

    @Test
    @DisplayName("Request keys are different from each other")
    void requestKeysVary() {
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < SAMPLES; i++) {
            keys.add(StoreTokens.newRequestKey());
        }

        assertThat(keys).hasSize(SAMPLES);
    }

    @Test
    @DisplayName("A store token is 43 base64url characters without padding, from 32 random bytes")
    void storeTokenIs43Base64UrlCharacters() {
        for (int i = 0; i < 20; i++) {
            assertThat(StoreTokens.newStoreToken()).matches(BASE64URL_43);
        }
    }

    @Test
    @DisplayName("Store tokens are different from each other")
    void storeTokensVary() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < SAMPLES; i++) {
            tokens.add(StoreTokens.newStoreToken());
        }

        assertThat(tokens).hasSize(SAMPLES);
    }

    @Test
    @DisplayName("The SHA-256 of a known value matches the published test vector")
    void sha256MatchesKnownVector() {
        assertThat(StoreTokens.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    @DisplayName("The SHA-256 of the empty string matches the published test vector")
    void sha256OfEmptyStringMatchesKnownVector() {
        assertThat(StoreTokens.sha256Hex(""))
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test
    @DisplayName("The hash is deterministic: the same value always gives the same hash")
    void sha256IsDeterministic() {
        assertThat(StoreTokens.sha256Hex("store-token")).isEqualTo(StoreTokens.sha256Hex("store-token"));
    }

    @Test
    @DisplayName("Different values give different hashes")
    void sha256DiffersForDifferentValues() {
        assertThat(StoreTokens.sha256Hex("store-token")).isNotEqualTo(StoreTokens.sha256Hex("store-token "));
    }

    @Test
    @DisplayName("The hash is 64 lower-case hexadecimal characters")
    void sha256IsLowerCaseHex64() {
        assertThat(StoreTokens.sha256Hex("store-token")).matches(LOWER_HEX_64);
    }

    @Test
    @DisplayName("The hash of a non-ASCII value is computed over its UTF-8 bytes")
    void sha256UsesUtf8() throws Exception {
        String value = "ñandú";
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));

        assertThat(StoreTokens.sha256Hex(value)).isEqualTo(HexFormat.of().formatHex(digest));
    }
}
