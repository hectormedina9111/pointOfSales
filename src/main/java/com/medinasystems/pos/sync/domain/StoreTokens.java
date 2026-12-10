package com.medinasystems.pos.sync.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Random secrets of the store connection and the SHA-256 hashes kept in their place. Plain SHA-256 is enough here:
 * the secrets are random and long, so they cannot be guessed from the hash.
 */
public final class StoreTokens {

    /** Upper-case letters and digits without the look-alikes I, L, O, 0 and 1. */
    private static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    /** Length of the verification code the store shows and the administrator compares. */
    public static final int VERIFICATION_CODE_LENGTH = 6;
    private static final int TOKEN_BYTES = 32;
    /** 36 random bytes are 48 characters in base64url. */
    private static final int REQUEST_KEY_BYTES = 36;

    private static final SecureRandom RANDOM = new SecureRandom();

    private StoreTokens() {
    }

    /** A new verification code for a connection request: six characters from a 31-character alphabet. */
    public static String newVerificationCode() {
        StringBuilder code = new StringBuilder(VERIFICATION_CODE_LENGTH);
        for (int i = 0; i < VERIFICATION_CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    /** A new secret for a connection request, 48 characters in base64url. The store keeps it; the central node keeps its hash. */
    public static String newRequestKey() {
        byte[] bytes = new byte[REQUEST_KEY_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** A new permanent store token: 32 random bytes in base64url, without padding. */
    public static String newStoreToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** SHA-256 of the value, in lower-case hexadecimal (64 characters). */
    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available on this JVM", ex);
        }
    }
}
