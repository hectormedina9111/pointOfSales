package com.medinasystems.pos.sync.application;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sync settings bound from {@code pos.sync.*}.
 *
 * @param activationCode store side: the code the store uses to activate itself (env POS_ACTIVATION_CODE)
 * @param extraSequences named sequences that are not the identity of a table and must also live in the node's id range,
 *                       such as sale_internal_number_seq (set in application.yml)
 */
@ConfigurationProperties("pos.sync")
public record SyncProperties(String activationCode, List<String> extraSequences) {

    /** Trims the code: an .env file saved with Windows line endings leaves a trailing carriage return in the value. */
    public SyncProperties {
        activationCode = activationCode == null ? null : activationCode.strip();
    }
}
