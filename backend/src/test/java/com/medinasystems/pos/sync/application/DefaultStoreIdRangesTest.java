package com.medinasystems.pos.sync.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.medinasystems.pos.sync.domain.StoreNode;
import com.medinasystems.pos.sync.infrastructure.StoreNodeRepository;

/**
 * Covers UT-10 (id range per store) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class DefaultStoreIdRangesTest {

    private static final long STORE_NODE_ID = 1L;
    private static final long UNKNOWN_STORE_NODE_ID = 99L;

    /** Range of store 1: 1 000 000 001 to 1 999 999 999. */
    private static final long STORE_1_FIRST_ID = 1_000_000_001L;
    private static final long STORE_1_LAST_ID = 1_999_999_999L;
    private static final long STORE_1_MIDDLE_ID = 1_500_000_000L;

    @Mock
    private StoreNodeRepository nodes;

    @Test
    @DisplayName("Accepts the first id of the store range")
    void acceptsFirstIdOfRange() {
        givenStoreOne();

        assertThat(newRanges().contains(STORE_NODE_ID, STORE_1_FIRST_ID)).isTrue();
    }

    @Test
    @DisplayName("Accepts the last id of the store range")
    void acceptsLastIdOfRange() {
        givenStoreOne();

        assertThat(newRanges().contains(STORE_NODE_ID, STORE_1_LAST_ID)).isTrue();
    }

    @Test
    @DisplayName("Accepts an id in the middle of the store range")
    void acceptsIdInsideRange() {
        givenStoreOne();

        assertThat(newRanges().contains(STORE_NODE_ID, STORE_1_MIDDLE_ID)).isTrue();
    }

    @ParameterizedTest(name = "id {0} is outside the range of store 1")
    @ValueSource(longs = {
            1_000_000_000L,  // one below the first id of store 1: in no range at all
            2_000_000_000L,  // one above the last id of store 1: in no range at all
            2_000_000_001L,  // first id of store 2, another store's range
            5L,              // a central id
            999_999_999L,    // last central id
            0L,
            -1L
    })
    @DisplayName("Rejects ids outside the range of the store, including the central and other stores' ids")
    void rejectsIdOutsideRange(long id) {
        givenStoreOne();

        assertThat(newRanges().contains(STORE_NODE_ID, id)).isFalse();
    }

    @Test
    @DisplayName("Rejects every id for a store node that does not exist")
    void rejectsIdForUnknownStoreNode() {
        when(nodes.findById(UNKNOWN_STORE_NODE_ID)).thenReturn(Optional.empty());

        assertThat(newRanges().contains(UNKNOWN_STORE_NODE_ID, STORE_1_FIRST_ID)).isFalse();
    }

    private void givenStoreOne() {
        when(nodes.findById(STORE_NODE_ID)).thenReturn(Optional.of(new StoreNode(1, 10L)));
    }

    private DefaultStoreIdRanges newRanges() {
        return new DefaultStoreIdRanges(nodes);
    }
}
