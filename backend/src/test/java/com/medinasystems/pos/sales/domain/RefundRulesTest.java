package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-08 (returns, refund part) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class RefundRulesTest {

    private static final BigDecimal TOTAL = new BigDecimal("115.00");
    private static final PaymentMethod CASH = new PaymentMethod("CASH", "Cash", false, true, true);
    private static final PaymentMethod CARD = new PaymentMethod("CARD", "Card", true, false, true);
    private static final PaymentMethod TRANSFER = new PaymentMethod("TRANSFER", "Transfer", true, false, true);
    private static final PaymentMethod CREDIT_NOTE =
            new PaymentMethod(PaymentRules.CREDIT_NOTE, "Credit note", false, false, true);

    @Test
    @DisplayName("Refunds with a credit note on a later day when nothing is refunded")
    void laterDayWithoutRefundsIssuesCreditNote() {
        RefundMethod method = RefundRules.check(TOTAL, false, List.of(), Map.of(), Map.of());

        assertThat(method).isEqualTo(RefundMethod.CREDIT_NOTE);
    }

    @Test
    @DisplayName("Issues a credit note on a later day when the refund list is null")
    void laterDayWithNullRefundsIssuesCreditNote() {
        RefundMethod method = RefundRules.check(TOTAL, false, null, Map.of("CASH", TOTAL), Map.of());

        assertThat(method).isEqualTo(RefundMethod.CREDIT_NOTE);
    }

    @Test
    @DisplayName("Rejects a refund given now on a later day, since only a credit note is issued")
    void laterDayWithRefundIsRejected() {
        assertThatThrownBy(() -> RefundRules.check(TOTAL, false, List.of(cash("115.00")),
                Map.of("CASH", TOTAL), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("REFUND_METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("Refunds in cash on the day of the sale when cash equals the total")
    void sameDayAllCashIsCash() {
        RefundMethod method = RefundRules.check(TOTAL, true, List.of(cash("115.00")),
                Map.of("CASH", TOTAL), Map.of());

        assertThat(method).isEqualTo(RefundMethod.CASH);
    }

    @Test
    @DisplayName("Refunds with the card the sale was paid with on the day of the sale")
    void sameDayCardIsOriginalMethod() {
        RefundMethod method = RefundRules.check(TOTAL, true, List.of(card("115.00")),
                Map.of("CARD", TOTAL), Map.of());

        assertThat(method).isEqualTo(RefundMethod.ORIGINAL_METHOD);
    }

    @Test
    @DisplayName("Refunds a mix of cash and card as original method when the sale had a card payment")
    void sameDayCashAndCardMixIsOriginalMethod() {
        RefundMethod method = RefundRules.check(TOTAL, true,
                List.of(cash("100.00"), card("15.00")), Map.of("CARD", TOTAL), Map.of());

        assertThat(method).isEqualTo(RefundMethod.ORIGINAL_METHOD);
    }

    @Test
    @DisplayName("Rejects a same-day return that gives no refund")
    void sameDayWithoutRefundsIsRejected() {
        assertThatThrownBy(() -> RefundRules.check(TOTAL, true, List.of(), Map.of("CASH", TOTAL), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("REFUNDS_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a same-day refund with a method the sale was not paid with")
    void sameDayMethodNotUsedInSaleIsRejected() {
        assertThatThrownBy(() -> RefundRules.check(TOTAL, true, List.of(transfer("115.00")),
                Map.of("CASH", TOTAL), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("REFUND_METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("Rejects a same-day refund with a credit note, which is never given back")
    void sameDayCreditNoteRefundIsRejected() {
        assertThatThrownBy(() -> RefundRules.check(TOTAL, true, List.of(creditNote("115.00", "NC-1")),
                Map.of("CASH", TOTAL), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("REFUND_METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("Rejects a card refund above the card amount left after earlier refunds")
    void cardRefundAboveAmountPaidIsRejected() {
        assertThatThrownBy(() -> RefundRules.check(new BigDecimal("50.00"), true, List.of(card("50.00")),
                Map.of("CARD", new BigDecimal("100.00")), Map.of("CARD", new BigDecimal("60.00"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("REFUND_EXCEEDS_PAID"));
    }

    /**
     * The refunds are checked against the total: 100.00 of cash is a valid payment on its own, so the payment rules
     * pass, and the mismatch is found afterwards. The code is RETURN_REFUND_MISMATCH, not PAYMENTS_DO_NOT_MATCH_TOTAL.
     */
    @Test
    @DisplayName("Rejects refunds that do not add up to the return total with RETURN_REFUND_MISMATCH")
    void refundsNotAddingUpToTotalAreRejected() {
        assertThatThrownBy(() -> RefundRules.check(TOTAL, true, List.of(cash("100.00")),
                Map.of("CASH", TOTAL), Map.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("RETURN_REFUND_MISMATCH"));
    }

    private static PaymentDraft cash(String amount) {
        return new PaymentDraft(CASH, new BigDecimal(amount), null, null, null);
    }

    private static PaymentDraft card(String amount) {
        return new PaymentDraft(CARD, new BigDecimal(amount), null, "AUTH2", "1234");
    }

    private static PaymentDraft transfer(String amount) {
        return new PaymentDraft(TRANSFER, new BigDecimal(amount), null, "TRF-1", null);
    }

    private static PaymentDraft creditNote(String amount, String number) {
        return new PaymentDraft(CREDIT_NOTE, new BigDecimal(amount), null, null, null, number, null, null);
    }
}
