package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Covers UT-09 (credit note) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CreditNoteRedemptionTest {

    private static final long CREDIT_NOTE_ID = 10L;
    private static final String KEY = "pay-0001";
    private static final long STORE_NODE_ID = 1_000_000_000L;
    private static final long SALE_ID = 5_000_000_001L;

    @Test
    @DisplayName("A new redemption is applied, with the amount scaled to two decimals")
    void newRedemptionIsApplied() {
        CreditNoteRedemption redemption = newRedemption("40");

        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.APPLIED);
        assertThat(redemption.isApplied()).isTrue();
        assertThat(redemption.isConfirmed()).isFalse();
        assertThat(redemption.isReleased()).isFalse();
        assertThat(redemption.getAmount()).isEqualTo(new BigDecimal("40.00"));
        assertThat(redemption.getCreditNoteId()).isEqualTo(CREDIT_NOTE_ID);
        assertThat(redemption.getRedemptionKey()).isEqualTo(KEY);
        assertThat(redemption.getStoreNodeId()).isEqualTo(STORE_NODE_ID);
        assertThat(redemption.getSaleId()).isNull();
    }

    @Test
    @DisplayName("Is the same request when note, amount and store match, even if the amount has other scale")
    void sameRequestWhenNoteAmountAndStoreMatch() {
        CreditNoteRedemption redemption = newRedemption("40");

        assertThat(redemption.isSameRequest(CREDIT_NOTE_ID, new BigDecimal("40"), STORE_NODE_ID)).isTrue();
        assertThat(redemption.isSameRequest(CREDIT_NOTE_ID, new BigDecimal("40.00"), STORE_NODE_ID)).isTrue();
    }

    @Test
    @DisplayName("Is not the same request when the note differs")
    void differentNoteIsNotSameRequest() {
        CreditNoteRedemption redemption = newRedemption("40");

        assertThat(redemption.isSameRequest(CREDIT_NOTE_ID + 1, new BigDecimal("40"), STORE_NODE_ID)).isFalse();
    }

    @Test
    @DisplayName("Is not the same request when the amount differs")
    void differentAmountIsNotSameRequest() {
        CreditNoteRedemption redemption = newRedemption("40");

        assertThat(redemption.isSameRequest(CREDIT_NOTE_ID, new BigDecimal("40.01"), STORE_NODE_ID)).isFalse();
    }

    @Test
    @DisplayName("Is not the same request when the store differs")
    void differentStoreIsNotSameRequest() {
        CreditNoteRedemption redemption = newRedemption("40");

        assertThat(redemption.isSameRequest(CREDIT_NOTE_ID, new BigDecimal("40"), STORE_NODE_ID + 1_000_000_000L))
                .isFalse();
    }

    @Test
    @DisplayName("A released redemption is not applied, and applying it again makes it applied")
    void releaseAndReapplyChangeStatus() {
        CreditNoteRedemption redemption = newRedemption("40");

        redemption.release();

        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.RELEASED);
        assertThat(redemption.isReleased()).isTrue();
        assertThat(redemption.isApplied()).isFalse();

        redemption.reapply();

        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.APPLIED);
        assertThat(redemption.isApplied()).isTrue();
        assertThat(redemption.isReleased()).isFalse();
    }

    @Test
    @DisplayName("Confirming with a sale makes the redemption confirmed and keeps the sale id")
    void confirmRecordsSale() {
        CreditNoteRedemption redemption = newRedemption("40");

        redemption.confirm(SALE_ID);

        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.CONFIRMED);
        assertThat(redemption.isConfirmed()).isTrue();
        assertThat(redemption.isApplied()).isTrue();
        assertThat(redemption.getSaleId()).isEqualTo(SALE_ID);
    }

    private static CreditNoteRedemption newRedemption(String amount) {
        return new CreditNoteRedemption(CREDIT_NOTE_ID, KEY, new BigDecimal(amount), STORE_NODE_ID);
    }
}
