package com.medinasystems.pos.sync.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Covers UT-10 (id range per store) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class StoreNodeIdRangeTest {

    /** Last id of the central node: ids 1 to 999 999 999 belong to the central node. */
    private static final long CENTRAL_LAST_ID = 999_999_999L;

    @ParameterizedTest(name = "store {0} gets ids {1} to {2}")
    @CsvSource({
            "1, 1000000001, 1999999999",
            "2, 2000000001, 2999999999",
            "15, 15000000001, 15999999999",
            "32767, 32767000000001, 32767999999999"
    })
    @DisplayName("Gives each store the ids from its number times one billion plus one up to the next billion minus one")
    void storeGetsItsOwnIdRange(int nodeNumber, long expectedStart, long expectedEnd) {
        StoreNode node = new StoreNode(nodeNumber, null);

        assertThat(node.getIdRangeStart()).isEqualTo(expectedStart);
        assertThat(node.getIdRangeEnd()).isEqualTo(expectedEnd);
    }

    @ParameterizedTest(name = "store {0} starts above the central range")
    @ValueSource(ints = {1, 2, 15, StoreNode.MAX_NODE_NUMBER})
    @DisplayName("Keeps every store range above the ids of the central node")
    void storeRangeStartsAboveCentralRange(int nodeNumber) {
        StoreNode node = new StoreNode(nodeNumber, null);

        assertThat(node.getIdRangeStart()).isGreaterThan(CENTRAL_LAST_ID);
    }

    @Test
    @DisplayName("Keeps the range of each store below the range of the next store")
    void consecutiveStoreRangesDoNotOverlap() {
        for (int nodeNumber = 1; nodeNumber < StoreNode.MAX_NODE_NUMBER; nodeNumber++) {
            StoreNode current = new StoreNode(nodeNumber, null);
            StoreNode next = new StoreNode(nodeNumber + 1, null);

            assertThat(current.getIdRangeEnd())
                    .as("end of store %d", nodeNumber)
                    .isLessThan(next.getIdRangeStart());
        }
    }

    @ParameterizedTest(name = "node number {0} is rejected")
    @ValueSource(ints = {0, -1, -15})
    @DisplayName("Rejects a store node number of zero or below")
    void rejectsNodeNumberBelowOne(int nodeNumber) {
        assertThatThrownBy(() -> new StoreNode(nodeNumber, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Rejects a store node number above the maximum, so its range stays inside the long id space")
    void rejectsNodeNumberAboveMaximum() {
        assertThatThrownBy(() -> new StoreNode(StoreNode.MAX_NODE_NUMBER + 1, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A new store starts in the PENDING status, not connected yet")
    void newStoreIsPending() {
        StoreNode node = new StoreNode(1, 10L);

        assertThat(node.getStatus()).isEqualTo(StoreNodeStatus.PENDING);
    }
}
