package com.medinasystems.pos.sync.application;

import java.time.Instant;

/**
 * The store's connection as its screen shows it. {@code status} is CONNECTED, PENDING, REJECTED or NOT_SENT. The
 * verification code is the one the administrator compares with the central node. The error and reason are codes.
 */
public record StoreConnectionView(String status, String verificationCode, Integer nodeNumber, Instant sentAt,
                                  Instant lastCheckedAt, String lastError, String rejectReason) {
}
