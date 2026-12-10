package com.medinasystems.pos.sync.application;

import java.time.Instant;

import com.medinasystems.pos.sync.domain.ConnectionRequestStatus;

/**
 * A connection request as the administrator sees it. {@code replacesActiveNode} is computed while the request is pending
 * (the store number is connected now) and stored once it is decided.
 */
public record StoreConnectionRequestView(Long id, int nodeNumber, String hostname, String ipAddress, String appVersion,
                                         String verificationCode, ConnectionRequestStatus status,
                                         boolean replacesActiveNode, Long storeNodeId, String decidedByName,
                                         Instant decidedAt, String rejectReason, Instant createdAt) {
}
