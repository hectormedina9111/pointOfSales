package com.medinasystems.pos.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-04 (payments and change) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class PaymentRulesTest {

    private static final BigDecimal TOTAL = new BigDecimal("115.00");
    private static final PaymentMethod CASH = new PaymentMethod("CASH", "Cash", false, true, true);
    private static final PaymentMethod CARD = new PaymentMethod("CARD", "Card", true, false, true);
    private static final PaymentMethod TRANSFER = new PaymentMethod("TRANSFER", "Transfer", true, false, true);
    private static final PaymentMethod CREDIT_NOTE =
            new PaymentMethod(PaymentRules.CREDIT_NOTE, "Credit note", false, false, true);

    @Test
    @DisplayName("Gives no change when cash equals the total and no amount is received")
    void exactCashGivesNoChange() {
        BigDecimal change = PaymentRules.check(TOTAL, List.of(cash("115.00")));

        assertThat(change).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @DisplayName("Gives the amount received minus the cash payment as change")
    void cashReceivedAboveTotalGivesChange() {
        BigDecimal change = PaymentRules.check(TOTAL, List.of(cashReceived("115.00", "200.00")));

        assertThat(change).isEqualTo(new BigDecimal("85.00"));
    }

    @Test
    @DisplayName("Counts only the cash over its pending amount as change in a mixed payment")
    void mixedPaymentGivesChangeOnlyFromCash() {
        BigDecimal change = PaymentRules.check(TOTAL,
                List.of(cashReceived("100.00", "120.00"), card("15.00")));

        assertThat(change).isEqualTo(new BigDecimal("20.00"));
    }

    @Test
    @DisplayName("Gives the change of a 290.00 sale paid with 300.00 in cash")
    void reportedCaseGivesTenOfChange() {
        BigDecimal change = PaymentRules.check(new BigDecimal("290.00"),
                List.of(cashReceived("290.00", "300.00")));

        assertThat(change).isEqualTo(new BigDecimal("10.00"));
    }

    @ParameterizedTest(name = "received {1} for 115.00 gives change {2}")
    @CsvSource({
            "115.00, 115.00, 0.00",
            "115.00, 200, 85.00",
            "115.00, 1000.5, 885.50"
    })
    @DisplayName("Returns the change with exactly two decimals")
    void changeHasScaleTwo(String total, String received, String expected) {
        BigDecimal change = PaymentRules.check(new BigDecimal(total),
                List.of(cashReceived(total, received)));

        assertThat(change).isEqualTo(new BigDecimal(expected));
        assertThat(change.scale()).isEqualTo(2);
    }

    @Test
    @DisplayName("Rejects payments that add up to less than the total")
    void paymentsBelowTotalAreRejected() {
        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(cash("100.00"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PAYMENTS_DO_NOT_MATCH_TOTAL"));
    }

    @Test
    @DisplayName("Rejects applied payments that add up to more than the total")
    void paymentsAboveTotalAreRejected() {
        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(cash("120.00"), card("15.00"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PAYMENTS_DO_NOT_MATCH_TOTAL"));
    }

    @Test
    @DisplayName("Rejects a sale without payments when the list is empty")
    void emptyPaymentListIsRejected() {
        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of()))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PAYMENTS_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a sale without payments when the list is null")
    void nullPaymentListIsRejected() {
        assertThatThrownBy(() -> PaymentRules.check(TOTAL, null))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PAYMENTS_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a payment whose method is inactive")
    void inactiveMethodIsRejected() {
        PaymentMethod inactive = new PaymentMethod("CASH", "Cash", false, true, false);
        PaymentDraft payment = new PaymentDraft(inactive, new BigDecimal("115.00"), null, null, null);

        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(payment)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PAYMENT_METHOD_INACTIVE"));
    }

    @ParameterizedTest(name = "amount {0} is rejected")
    @ValueSource(strings = {"0", "-1.00"})
    @DisplayName("Rejects a payment amount that is zero or negative")
    void zeroOrNegativeAmountIsRejected(String amount) {
        PaymentDraft payment = new PaymentDraft(CASH, new BigDecimal(amount), null, null, null);

        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(payment)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_PAYMENT_AMOUNT"));
    }

    @Test
    @DisplayName("Rejects a card payment without its reference")
    void cardWithoutReferenceIsRejected() {
        PaymentDraft payment = new PaymentDraft(CARD, new BigDecimal("115.00"), null, null, "1234");

        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(payment)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PAYMENT_REFERENCE_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects a transfer payment without its reference")
    void transferWithoutReferenceIsRejected() {
        PaymentDraft payment = new PaymentDraft(TRANSFER, new BigDecimal("115.00"), null, null, null);

        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(payment)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("PAYMENT_REFERENCE_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects an amount received on a method that does not give change")
    void amountReceivedOnCardIsRejected() {
        PaymentDraft payment = new PaymentDraft(CARD, new BigDecimal("115.00"), new BigDecimal("200.00"),
                "AUTH1", "1234");

        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(payment)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("AMOUNT_RECEIVED_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("Rejects cash received that is less than the payment")
    void cashReceivedBelowPaymentIsRejected() {
        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(cashReceived("115.00", "100.00"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("AMOUNT_RECEIVED_TOO_LOW"));
    }

    @ParameterizedTest(name = "card last four \"{0}\" is rejected")
    @ValueSource(strings = {"12a4", "123"})
    @DisplayName("Rejects a card last four that is not exactly four digits")
    void invalidCardLast4IsRejected(String last4) {
        PaymentDraft payment = new PaymentDraft(CARD, new BigDecimal("115.00"), null, "AUTH1", last4);

        assertThatThrownBy(() -> PaymentRules.check(TOTAL, List.of(payment)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_CARD_LAST4"));
    }

    @Test
    @DisplayName("Rejects a credit note payment without its number")
    void creditNoteWithoutNumberIsRejected() {
        assertThatThrownBy(() -> PaymentRules.check(TOTAL,
                List.of(creditNote("50.00", null), cash("65.00"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CREDIT_NOTE_NUMBER_REQUIRED"));
    }

    @Test
    @DisplayName("Rejects the same credit note paying twice in one sale")
    void sameCreditNoteTwiceIsRejected() {
        assertThatThrownBy(() -> PaymentRules.check(TOTAL,
                List.of(creditNote("50.00", "NC-1"), creditNote("50.00", "NC-1"), cash("15.00"))))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_CREDIT_NOTE_PAYMENT"));
    }

    @Test
    @DisplayName("Accepts a credit note used in part with the rest paid in cash, giving no change")
    void partialCreditNoteWithCashGivesNoChange() {
        BigDecimal change = PaymentRules.check(TOTAL,
                List.of(creditNote("50.00", "NC-1"), cash("65.00")));

        assertThat(change).isEqualTo(new BigDecimal("0.00"));
    }

    private static PaymentDraft cash(String amount) {
        return new PaymentDraft(CASH, new BigDecimal(amount), null, null, null);
    }

    private static PaymentDraft cashReceived(String amount, String received) {
        return new PaymentDraft(CASH, new BigDecimal(amount), new BigDecimal(received), null, null);
    }

    private static PaymentDraft card(String amount) {
        return new PaymentDraft(CARD, new BigDecimal(amount), null, "AUTH1", "1234");
    }

    private static PaymentDraft creditNote(String amount, String number) {
        return new PaymentDraft(CREDIT_NOTE, new BigDecimal(amount), null, null, null, number, null, null);
    }
}
