package com.medinasystems.pos.sync.application;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sync settings bound from {@code pos.sync.*}.
 *
 * @param extraSequences named sequences that are not the identity of a table and must also live in the node's id range,
 *                       such as sale_internal_number_seq (set in application.yml)
 */
@ConfigurationProperties("pos.sync")
public record SyncProperties(List<String> extraSequences) {
}
