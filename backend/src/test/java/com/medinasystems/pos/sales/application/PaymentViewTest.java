package com.medinasystems.pos.sales.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.medinasystems.pos.sales.domain.Payment;
import com.medinasystems.pos.sales.domain.PaymentMethod;

/** The credit note a payment shows: its own number first, so a note issued by another store shows at once. */
class PaymentViewTest {

    private static Payment payment(Long creditNoteId, String creditNoteNumber) {
        PaymentMethod method = mock(PaymentMethod.class);
        when(method.getCode()).thenReturn("CREDIT_NOTE");
        when(method.getName()).thenReturn("Credit note");
        Payment payment = mock(Payment.class);
        when(payment.getPaymentMethod()).thenReturn(method);
        when(payment.getAmount()).thenReturn(new BigDecimal("115.00"));
        when(payment.getCreditNoteId()).thenReturn(creditNoteId);
        when(payment.getCreditNoteNumber()).thenReturn(creditNoteNumber);
        return payment;
    }

    @Test
    @DisplayName("a payment shows the number it kept, even when the note has not reached this store yet")
    void keptNumberWithoutLocalNote() {
        PaymentView view = PaymentView.from(payment(1_000_000_007L, "TDA1-NC000001"), Map.of());

        assertThat(view.creditNoteNumber()).isEqualTo("TDA1-NC000001");
    }

    @Test
    @DisplayName("a payment made before the number was kept shows the number of the local note")
    void olderPaymentUsesLocalNote() {
        PaymentView view = PaymentView.from(payment(7L, null), Map.of(7L, "TDA1-NC000002"));

        assertThat(view.creditNoteNumber()).isEqualTo("TDA1-NC000002");
    }

    @Test
    @DisplayName("a payment that is not a credit note shows no number")
    void notACreditNote() {
        PaymentView view = PaymentView.from(payment(null, null), Map.of());

        assertThat(view.creditNoteNumber()).isNull();
    }
}
