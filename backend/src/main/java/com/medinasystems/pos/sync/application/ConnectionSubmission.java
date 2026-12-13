package com.medinasystems.pos.sync.application;

/** A connection request as a store sent it, with the address the central node saw. */
public record ConnectionSubmission(String requestKey, int nodeNumber, String hostname, String ipAddress,
                                   String appVersion, String verificationCode) {
}
