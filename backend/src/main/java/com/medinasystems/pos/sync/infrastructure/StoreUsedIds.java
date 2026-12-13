package com.medinasystems.pos.sync.infrastructure;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.medinasystems.pos.sync.application.SyncProperties;

/**
 * Central node: the highest id that a store already used inside its range. A replacement store starts its id sequences
 * after these, so its new documents never collide with the ones it uploaded before. Identity tables are read generically,
 * like {@link IdRangeSequenceAdjuster} does. Each extra sequence has a known source column, because a named sequence
 * has no table of its own.
 */
@Component
@Profile("central")
public class StoreUsedIds {

    /** Extra sequence to the query that returns the highest value it already handed out inside a range. */
    private static final Map<String, String> EXTRA_SOURCES = Map.of(
            "sale_internal_number_seq",
            "SELECT MAX(internal_number) FROM sale WHERE id BETWEEN ? AND ?");

    private final JdbcTemplate jdbc;
    private final IdRangeSequenceAdjuster sequences;
    private final List<String> extraSequences;

    /**
     * @throws IllegalStateException at startup when an extra sequence has no known source, so the configuration is fixed
     *                               before any store is approved
     */
    public StoreUsedIds(JdbcTemplate jdbc, IdRangeSequenceAdjuster sequences, SyncProperties properties) {
        this.jdbc = jdbc;
        this.sequences = sequences;
        this.extraSequences = properties.extraSequences() == null ? List.of() : List.copyOf(properties.extraSequences());
        for (String sequence : extraSequences) {
            if (!EXTRA_SOURCES.containsKey(sequence)) {
                throw new IllegalStateException("No source is known for the extra sequence " + sequence);
            }
        }
    }

    /** Table or sequence name to its highest used id inside {@code [rangeStart, rangeEnd]}. Names with no id are left out. */
    public Map<String, Long> within(long rangeStart, long rangeEnd) {
        Map<String, Long> used = new LinkedHashMap<>();
        for (String table : sequences.identitySequences().keySet()) {
            Long max = jdbc.queryForObject("SELECT MAX(id) FROM \"" + table + "\" WHERE id BETWEEN ? AND ?",
                    Long.class, rangeStart, rangeEnd);
            if (max != null) {
                used.put(table, max);
            }
        }
        for (String sequence : extraSequences) {
            Long max = jdbc.queryForObject(EXTRA_SOURCES.get(sequence), Long.class, rangeStart, rangeEnd);
            if (max != null) {
                used.put(sequence, max);
            }
        }
        return used;
    }
}
