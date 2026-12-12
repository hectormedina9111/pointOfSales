package com.medinasystems.pos.sales.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.customer.CustomerDirectory;
import com.medinasystems.pos.sales.application.CreditNoteRedemptionService.ReleaseOutcome;
import com.medinasystems.pos.sales.domain.CreditNote;
import com.medinasystems.pos.sales.domain.CreditNoteRedemption;
import com.medinasystems.pos.sales.domain.CreditNoteRedemptionStatus;
import com.medinasystems.pos.sales.domain.CreditNoteStatus;
import com.medinasystems.pos.sales.infrastructure.CreditNoteRedemptionRepository;
import com.medinasystems.pos.sales.infrastructure.CreditNoteRepository;
import com.medinasystems.pos.shared.BusinessConflictException;
import com.medinasystems.pos.shared.BusinessNotFoundException;
import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-09 (credit note) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
@ExtendWith(MockitoExtension.class)
class CreditNoteRedemptionServiceTest {

    private static final String NUMBER = "NC-000001";
    private static final String KEY = "pay-0001";
    private static final long NOTE_ID = 10L;
    private static final long REDEMPTION_ID = 20L;
    private static final long STORE = 1_000_000_000L;
    private static final long OTHER_STORE = 2_000_000_000L;
    private static final long SALE_ID = 5_000_000_001L;

    @Mock
    private CreditNoteRepository notes;
    @Mock
    private CreditNoteRedemptionRepository redemptions;
    @Mock
    private CustomerDirectory customers;

    private CreditNoteRedemptionService service;

    @BeforeEach
    void setUp() {
        service = new CreditNoteRedemptionService(notes, redemptions, customers);
        lenient().when(redemptions.save(any(CreditNoteRedemption.class))).thenAnswer(invocation -> {
            CreditNoteRedemption saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", REDEMPTION_ID);
            return saved;
        });
    }

    @Test
    @DisplayName("Redeems a partial amount: the balance drops and an applied redemption is saved")
    void redeemPartialAmountSpendsBalanceAndSavesRedemption() {
        CreditNote note = newNote();
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.empty());

        RedemptionResult result = service.redeem(NUMBER, KEY, new BigDecimal("40"), STORE);

        assertThat(result.balance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(result.redemptionId()).isEqualTo(REDEMPTION_ID);
        assertThat(result.creditNoteId()).isEqualTo(NOTE_ID);
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.ACTIVE);
        ArgumentCaptor<CreditNoteRedemption> saved = ArgumentCaptor.forClass(CreditNoteRedemption.class);
        verify(redemptions).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(CreditNoteRedemptionStatus.APPLIED);
        assertThat(saved.getValue().getAmount()).isEqualTo(new BigDecimal("40.00"));
        assertThat(saved.getValue().getCreditNoteId()).isEqualTo(NOTE_ID);
        assertThat(saved.getValue().getRedemptionKey()).isEqualTo(KEY);
        assertThat(saved.getValue().getStoreNodeId()).isEqualTo(STORE);
    }

    @Test
    @DisplayName("Redeems the full balance: the note becomes used")
    void redeemFullBalanceMakesNoteUsed() {
        CreditNote note = newNote();
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.empty());

        RedemptionResult result = service.redeem(NUMBER, KEY, new BigDecimal("115.00"), STORE);

        assertThat(result.balance()).isEqualTo(new BigDecimal("0.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.USED);
    }

    @Test
    @DisplayName("Rejects a redemption above the balance and saves nothing")
    void redeemAboveBalanceIsRejectedWithoutSaving() {
        CreditNote note = newNote();
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.redeem(NUMBER, KEY, new BigDecimal("115.01"), STORE))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CREDIT_NOTE_INSUFFICIENT_BALANCE"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("115.00"));
        verify(redemptions, never()).save(any(CreditNoteRedemption.class));
    }

    @Test
    @DisplayName("Rejects a redemption of an unknown note number with CREDIT_NOTE_NOT_FOUND")
    void redeemUnknownNumberIsNotFound() {
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.redeem(NUMBER, KEY, new BigDecimal("40"), STORE))
                .isInstanceOfSatisfying(BusinessNotFoundException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CREDIT_NOTE_NOT_FOUND"));
        verify(redemptions, never()).save(any(CreditNoteRedemption.class));
    }

    @Test
    @DisplayName("A retry with the same key and request spends the balance only once")
    void sameKeyAndRequestSpendsOnce() {
        CreditNote note = newNote();
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.empty());

        RedemptionResult first = service.redeem(NUMBER, KEY, new BigDecimal("40"), STORE);

        ArgumentCaptor<CreditNoteRedemption> saved = ArgumentCaptor.forClass(CreditNoteRedemption.class);
        verify(redemptions).save(saved.capture());
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.of(saved.getValue()));

        RedemptionResult second = service.redeem(NUMBER, KEY, new BigDecimal("40"), STORE);

        assertThat(second.redemptionId()).isEqualTo(first.redemptionId());
        assertThat(second.balance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        verify(redemptions, times(1)).save(any(CreditNoteRedemption.class));
    }

    @Test
    @DisplayName("Rejects a reused key with another amount as a redemption conflict")
    void sameKeyWithAnotherAmountIsConflict() {
        CreditNote note = newNote();
        note.spend(new BigDecimal("40"));
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.of(appliedRedemption(STORE)));

        assertThatThrownBy(() -> service.redeem(NUMBER, KEY, new BigDecimal("50"), STORE))
                .isInstanceOfSatisfying(BusinessConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CREDIT_NOTE_REDEMPTION_CONFLICT"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        verify(redemptions, never()).save(any(CreditNoteRedemption.class));
    }

    @Test
    @DisplayName("Rejects a reused key from another store as a redemption conflict")
    void sameKeyFromAnotherStoreIsConflict() {
        CreditNote note = newNote();
        note.spend(new BigDecimal("40"));
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.of(appliedRedemption(OTHER_STORE)));

        assertThatThrownBy(() -> service.redeem(NUMBER, KEY, new BigDecimal("40"), STORE))
                .isInstanceOfSatisfying(BusinessConflictException.class,
                        e -> assertThat(e.getCode()).isEqualTo("CREDIT_NOTE_REDEMPTION_CONFLICT"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        verify(redemptions, never()).save(any(CreditNoteRedemption.class));
    }

    @Test
    @DisplayName("A released key asked again takes the amount again and becomes applied")
    void releasedKeyAskedAgainTakesAmountAgain() {
        CreditNote note = newNote();
        CreditNoteRedemption released = appliedRedemption(STORE);
        released.release();
        when(notes.findByNumberForUpdate(NUMBER)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.of(released));

        RedemptionResult result = service.redeem(NUMBER, KEY, new BigDecimal("40"), STORE);

        assertThat(result.redemptionId()).isEqualTo(REDEMPTION_ID);
        assertThat(result.balance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(released.getStatus()).isEqualTo(CreditNoteRedemptionStatus.APPLIED);
        verify(redemptions, never()).save(any(CreditNoteRedemption.class));
    }

    @Test
    @DisplayName("Releasing an applied redemption restores the balance")
    void releaseAppliedRedemptionRestoresBalance() {
        CreditNote note = newNote();
        note.spend(new BigDecimal("40"));
        CreditNoteRedemption redemption = appliedRedemption(STORE);
        stubKeyLookup(note, redemption);

        ReleaseOutcome outcome = service.release(KEY, STORE);

        assertThat(outcome).isEqualTo(ReleaseOutcome.RELEASED);
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("115.00"));
        assertThat(note.getStatus()).isEqualTo(CreditNoteStatus.ACTIVE);
        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.RELEASED);
    }

    @Test
    @DisplayName("Releasing a confirmed redemption answers CONFIRMED and leaves the balance unchanged")
    void releaseConfirmedRedemptionKeepsBalance() {
        CreditNote note = newNote();
        note.spend(new BigDecimal("40"));
        CreditNoteRedemption redemption = appliedRedemption(STORE);
        redemption.confirm(SALE_ID);
        stubKeyLookup(note, redemption);

        ReleaseOutcome outcome = service.release(KEY, STORE);

        assertThat(outcome).isEqualTo(ReleaseOutcome.CONFIRMED);
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(redemption.isConfirmed()).isTrue();
    }

    @Test
    @DisplayName("Releasing an unknown key answers NOT_APPLIED")
    void releaseUnknownKeyIsNotApplied() {
        when(redemptions.findCreditNoteIdByRedemptionKey(KEY)).thenReturn(Optional.empty());

        ReleaseOutcome outcome = service.release(KEY, STORE);

        assertThat(outcome).isEqualTo(ReleaseOutcome.NOT_APPLIED);
        verify(notes, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("Releasing a key of another store answers NOT_APPLIED and keeps the redemption")
    void releaseFromAnotherStoreIsNotApplied() {
        CreditNote note = newNote();
        note.spend(new BigDecimal("40"));
        CreditNoteRedemption redemption = appliedRedemption(STORE);
        stubKeyLookup(note, redemption);

        ReleaseOutcome outcome = service.release(KEY, OTHER_STORE);

        assertThat(outcome).isEqualTo(ReleaseOutcome.NOT_APPLIED);
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("75.00"));
        assertThat(redemption.isApplied()).isTrue();
    }

    @Test
    @DisplayName("Releasing a key that was already released answers NOT_APPLIED and restores nothing")
    void releaseAlreadyReleasedIsNotApplied() {
        CreditNote note = newNote();
        CreditNoteRedemption redemption = appliedRedemption(STORE);
        redemption.release();
        stubKeyLookup(note, redemption);

        ReleaseOutcome outcome = service.release(KEY, STORE);

        assertThat(outcome).isEqualTo(ReleaseOutcome.NOT_APPLIED);
        assertThat(note.getBalance()).isEqualTo(new BigDecimal("115.00"));
    }

    @Test
    @DisplayName("Confirms the redemption of the same store with the sale id")
    void confirmRedemptionOfSameStore() {
        CreditNote note = newNote();
        note.spend(new BigDecimal("40"));
        CreditNoteRedemption redemption = appliedRedemption(STORE);
        stubKeyLookup(note, redemption);

        boolean confirmed = service.confirm(KEY, STORE, SALE_ID);

        assertThat(confirmed).isTrue();
        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.CONFIRMED);
        assertThat(redemption.getSaleId()).isEqualTo(SALE_ID);
    }

    @Test
    @DisplayName("Confirming an unknown key returns false")
    void confirmUnknownKeyReturnsFalse() {
        when(redemptions.findCreditNoteIdByRedemptionKey(KEY)).thenReturn(Optional.empty());

        boolean confirmed = service.confirm(KEY, STORE, SALE_ID);

        assertThat(confirmed).isFalse();
        verify(notes, never()).findByIdForUpdate(any());
    }

    @Test
    @DisplayName("Confirming a key of another store returns false and leaves the redemption applied")
    void confirmFromAnotherStoreReturnsFalse() {
        CreditNote note = newNote();
        note.spend(new BigDecimal("40"));
        CreditNoteRedemption redemption = appliedRedemption(STORE);
        stubKeyLookup(note, redemption);

        boolean confirmed = service.confirm(KEY, OTHER_STORE, SALE_ID);

        assertThat(confirmed).isFalse();
        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.APPLIED);
        assertThat(redemption.getSaleId()).isNull();
    }

    @Test
    @DisplayName("Confirming a released redemption returns false and keeps it released")
    void confirmReleasedRedemptionReturnsFalse() {
        CreditNote note = newNote();
        CreditNoteRedemption redemption = appliedRedemption(STORE);
        redemption.release();
        stubKeyLookup(note, redemption);

        boolean confirmed = service.confirm(KEY, STORE, SALE_ID);

        assertThat(confirmed).isFalse();
        assertThat(redemption.getStatus()).isEqualTo(CreditNoteRedemptionStatus.RELEASED);
        assertThat(redemption.getSaleId()).isNull();
    }

    private void stubKeyLookup(CreditNote note, CreditNoteRedemption redemption) {
        when(redemptions.findCreditNoteIdByRedemptionKey(KEY)).thenReturn(Optional.of(NOTE_ID));
        when(notes.findByIdForUpdate(NOTE_ID)).thenReturn(Optional.of(note));
        when(redemptions.findByRedemptionKey(KEY)).thenReturn(Optional.of(redemption));
    }

    private static CreditNote newNote() {
        CreditNote note = new CreditNote(NUMBER, 15L, 230L, 2L, new BigDecimal("115.00"),
                Instant.parse("2026-12-12T15:00:00Z"));
        ReflectionTestUtils.setField(note, "id", NOTE_ID);
        return note;
    }

    private static CreditNoteRedemption appliedRedemption(long storeNodeId) {
        CreditNoteRedemption redemption = new CreditNoteRedemption(NOTE_ID, KEY, new BigDecimal("40"), storeNodeId);
        ReflectionTestUtils.setField(redemption, "id", REDEMPTION_ID);
        return redemption;
    }
}
