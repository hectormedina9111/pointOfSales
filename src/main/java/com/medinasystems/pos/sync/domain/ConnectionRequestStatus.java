package com.medinasystems.pos.sync.domain;

/** Life cycle of a store connection request, as the central node keeps it. */
public enum ConnectionRequestStatus {
    /** Sent by a store, waiting for the administrator. */
    PENDING,
    /** Approved: the store has not collected its credentials yet. */
    APPROVED,
    /** Rejected, superseded by a newer request of the same store number, or refused because the store was revoked. */
    REJECTED,
    /** Approved and collected: the store received its credentials once. */
    COLLECTED
}
