package com.medinasystems.pos.support;

import java.util.UUID;

/**
 * Values shared by the integration tests, kept in one place. They are test values only: no real password or token is
 * ever written in the tests.
 */
public final class TestData {

    /** The password of every test user once the initial password was changed. */
    public static final String PASSWORD = "Test-Pass-123";

    /** The password an administrator gives a new user; the user must change it at the first sign-in. */
    public static final String INITIAL_PASSWORD = "Initial-Pass-123";

    public static final String NEW_PASSWORD = "Brand-New-Pass-456";
    public static final String WRONG_PASSWORD = "Wrong-Pass-999";

    /** The initial administrator's password in the tests (in production it comes from POS_ADMIN_INITIAL_PASSWORD). */
    public static final String ADMIN_INITIAL_PASSWORD = "Admin-Initial-123";

    public static final String ADMIN_ROLE = "ADMIN";

    /** Seeded at the first startup of the central node. */
    public static final String COUNTRY = "HN";
    public static final String TAX = "ISV15";
    public static final String UNIT = "UNIT";
    public static final String CASH = "CASH";

    /** Price of the product the store harness sells, ISV included. */
    public static final String PRICE = "115.00";

    private TestData() {
    }

    /** A name no other test uses, such as {@code "user-1a2b3c4d"}. */
    public static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** A short upper-case code no other test uses, such as {@code "B1A2B3C"}, for fields limited to a few letters. */
    public static String uniqueCode(String prefix) {
        return (prefix + UUID.randomUUID().toString().replace("-", "")).substring(0, 8).toUpperCase();
    }
}
