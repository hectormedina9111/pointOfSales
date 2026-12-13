package com.medinasystems.pos.sync.application;

import java.util.Map;

/**
 * What an approved store receives once, when it collects its connection: its identity, its permanent token and the
 * highest ids it already used in its range, by table or sequence name. The token is secret: it is never logged, and it
 * is returned only to the collecting call.
 */
public record ConnectionActivation(long storeNodeId, int nodeNumber, Long branchId, long idRangeStart, long idRangeEnd,
                                   String storeToken, Map<String, Long> lastUsedIds) {

    public ConnectionActivation {
        lastUsedIds = lastUsedIds == null ? Map.of() : Map.copyOf(lastUsedIds);
    }
}
