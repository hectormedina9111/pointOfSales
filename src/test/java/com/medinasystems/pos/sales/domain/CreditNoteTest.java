package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-09 (credit note) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CreditNoteTest {

    private static final String NUMBER = "NC-000001";
    private static final long CUSTOMER_ID = 15L;
    private static final long RETURN_SALE_ID = 230L;
    private static final long BRANCH_ID = 2L;
    private static final Instant ISSUED_AT = Instant.parse("2026-12-12T15:00:00Z");

    @Test
    @DisplayName("Issues a note for the whole return amount with the balance equal to the amount")
    void newNoteHasBalanceEqualToAmount() {
        CreditNote note = newNote("115");

        assertThat(note.getAmount()).isEqualTo(new BigDecimal("115.00"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("115.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.ACTIVE);
        assertThat(note.getNumber()).isEqualTo(NUMBER);
        assertThat(note.getCustomerId()).isEqualTo(CUSTOMER_ID);
        assertThat(note.getReturnSaleId()).isEqualTo(RETURN_SALE_ID);
        assertThat(note.getBranchId()).isEqualTo(BRANCH_ID);
        assertThat(note.getIssuedAt()).isEqualTo(ISSUED_AT);
    }

    @Test
    @DisplayName("Spending the full balance leaves zero and makes the note used")
    void spendingFullBalanceMarksNoteUsed() {
        CreditNote note = newNote("115.00");

        note.spend(new BigDecimal("115.00"));

        assertThat(note.getBalance()).isEqualTo(new BigDecimal("0.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.USED);
    }

    @Test
    @DisplayName("A partial spend reduces the balance and keeps the note active")
    void partialSpendKeepsNoteActive() {
        CreditNote note = newNote("115.00");

        note.spend(new BigDecimal("40.00"));

        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.ACTIVE);
    }

    @Test
    @DisplayName("Several partial spends until the balance is used up make the note used")
    void severalPartialSpendsUseUpNote() {
        CreditNote note = newNote("115.00");

        note.spend(new BigDecimal("40.00"));
        note.spend(new BigDecimal("50.00"));
        note.spend(new BigDecimal("25.00"));

        assertThat(note.getBalance()).isEqualTo(new BigDecimal("0.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.USED);
    }

    @Test
    @DisplayName("Rejects a spend above the balance and leaves the balance and status unchanged")
    void spendingMoreThanBalanceIsRejected() {
        CreditNote note = newNote("115.00");

        assertThatThrownBy(() -> note.spend(new BigDecimal("115.01")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CREDIT_NOTE_INSUFFICIENT_BALANCE"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("115.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.ACTIVE);
    }

    @Test
    @DisplayName("Rejects any spend on a used note, even one cent")
    void spendingOnUsedNoteIsRejected() {
        CreditNote note = newNote("115.00");
        note.spend(new BigDecimal("115.00"));

        assertThatThrownBy(() -> note.spend(new BigDecimal("0.01")))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CREDIT_NOTE_INSUFFICIENT_BALANCE"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("0.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.USED);
    }

    @Test
    @DisplayName("Rounds the spent amount half up to cents before taking it from the balance")
    void spentAmountIsRoundedHalfUpBeforeComparing() {
        CreditNote note = newNote("115.00");

        note.spend(new BigDecimal("40.005"));

        assertThat(note.getBalance()).isEqualTo(new BigDecimal("74.99"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.ACTIVE);
    }

    @Test
    @DisplayName("Restoring an amount gives it back to the balance and makes a used note active again")
    void restoreGivesBackAmountAndReactivatesNote() {
        CreditNote note = newNote("115.00");
        note.spend(new BigDecimal("115.00"));

        note.restore(new BigDecimal("115.00"));

        assertThat(note.getBalance()).isEqualTo(new BigDecimal("115.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.ACTIVE);
    }

    private static CreditNote newNote(String amount) {
        return new CreditNote(NUMBER, CUSTOMER_ID, RETURN_SALE_ID, BRANCH_ID, new BigDecimal(amount), ISSUED_AT);
    }
}
