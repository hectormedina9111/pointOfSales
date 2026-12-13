package com.medinasystems.pos.sync.application;

/**
 * Answer to a store that asks about its connection request. {@code activation} is present only on the first answer
 * after the approval; the status is then COLLECTED and later answers carry no credentials.
 */
public record ConnectionStatusView(String status, String rejectReason, ConnectionActivation activation) {
}
