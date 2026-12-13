package com.medinasystems.pos.cash.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.medinasystems.pos.shared.BusinessRuleException;

/**
 * Covers UT-15 (cash count and register rules) of the stage 2 test plan in docs/plan.md, section "Etapa 2: pruebas".
 */
class CashSessionTest {

    private static final long SESSION_ID = 1L;
    private static final long REGISTER_ID = 3L;
    private static final long OWNER_ID = 7L;
    private static final long OTHER_USER_ID = 8L;
    private static final long AUTHORIZER_ID = 9L;
    private static final String CASH = "CASH";
    private static final String CARD = "CARD";
    private static final Instant OPENED_AT = Instant.parse("2026-12-12T13:00:00Z");
    private static final Instant MOVED_AT = Instant.parse("2026-12-12T15:00:00Z");
    private static final Instant CLOSED_AT = Instant.parse("2026-12-12T22:00:00Z");

    @Test
    @DisplayName("Opens a session with the float, register, cashier and opening time, and no closing data")
    void openedSessionHasFloatAndNoClosingData() {
        CashSession session = openSession("100");

        assertThat(session.getStatus()).isEqualTo(CashSessionStatus.OPEN);
        assertThat(session.getCashRegisterId()).isEqualTo(REGISTER_ID);
        assertThat(session.getUserId()).isEqualTo(OWNER_ID);
        assertThat(session.getOpeningAmount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(session.getOpenedAt()).isEqualTo(OPENED_AT);
        assertThat(session.getClosedAt()).isNull();
        assertThat(session.getExpectedTotal()).isNull();
        assertThat(session.getCountedTotal()).isNull();
        assertThat(session.getDifference()).isNull();
        assertThat(session.getCountDetail()).isEmpty();
        assertThat(session.getNotes()).isNull();
    }

    @Test
    @DisplayName("Accepts a zero opening float")
    void acceptsZeroFloat() {
        CashSession session = openSession("0");

        assertThat(session.getOpeningAmount()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @DisplayName("Rounds the opening float half up to cents")
    void roundsFloatHalfUpToCents() {
        CashSession session = openSession("100.005");

        assertThat(session.getOpeningAmount()).isEqualTo(new BigDecimal("100.01"));
    }

    @Test
    @DisplayName("Rejects a negative opening float with NEGATIVE_AMOUNT")
    void rejectsNegativeFloat() {
        assertThatThrownBy(() -> CashSession.open(REGISTER_ID, OWNER_ID, new BigDecimal("-0.01"), OPENED_AT))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NEGATIVE_AMOUNT"));
    }

    @Test
    @DisplayName("Accepts a float that rounds to zero, because the sign is checked after rounding")
    void acceptsFloatThatRoundsToZero() {
        CashSession session = openSession("-0.004");

        assertThat(session.getOpeningAmount()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @DisplayName("Rejects a missing opening float")
    void rejectsNullFloat() {
        assertThatThrownBy(() -> CashSession.open(REGISTER_ID, OWNER_ID, null, OPENED_AT))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("amount is required");
    }

    @Test
    @DisplayName("Rejects a missing opening time")
    void rejectsNullOpeningTime() {
        assertThatThrownBy(() -> CashSession.open(REGISTER_ID, OWNER_ID, new BigDecimal("100"), null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("openedAt is required");
    }

    @Test
    @DisplayName("The owner can change an open session")
    void ownerCanChangeOpenSession() {
        CashSession session = openSession();

        session.requireOpenBy(OWNER_ID);
    }

    @Test
    @DisplayName("Another cashier is rejected with SESSION_NOT_OWNED on an open session")
    void otherCashierIsRejectedOnOpenSession() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.requireOpenBy(OTHER_USER_ID))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SESSION_NOT_OWNED"));
    }

    @Test
    @DisplayName("The owner is rejected with SESSION_NOT_OPEN once the session is closed")
    void ownerIsRejectedOnClosedSession() {
        CashSession session = closedSession();

        assertThatThrownBy(() -> session.requireOpenBy(OWNER_ID))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SESSION_NOT_OPEN"));
    }

    @Test
    @DisplayName("Ownership is checked before status: another cashier on a closed session gets SESSION_NOT_OWNED")
    void ownershipIsCheckedBeforeStatus() {
        CashSession session = closedSession();

        assertThatThrownBy(() -> session.requireOpenBy(OTHER_USER_ID))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SESSION_NOT_OWNED"));
    }

    @Test
    @DisplayName("Records a deposit with the session, the cashier and no authorizer")
    void recordsDepositWithSessionAndCashier() {
        CashSession session = openSession();

        CashMovement movement = session.addMovement(OWNER_ID, CashMovementType.DEPOSIT, new BigDecimal("20.00"),
                "Change for the drawer", null, MOVED_AT);

        assertThat(movement.getCashSessionId()).isEqualTo(SESSION_ID);
        assertThat(movement.getType()).isEqualTo(CashMovementType.DEPOSIT);
        assertThat(movement.getAmount()).isEqualTo(new BigDecimal("20.00"));
        assertThat(movement.getReason()).isEqualTo("Change for the drawer");
        assertThat(movement.getMovedAt()).isEqualTo(MOVED_AT);
        assertThat(movement.getUserId()).isEqualTo(OWNER_ID);
        assertThat(movement.getAuthorizedBy()).isNull();
    }

    @Test
    @DisplayName("Records a withdrawal with the authorizer and the amount rounded to cents")
    void recordsWithdrawalWithAuthorizer() {
        CashSession session = openSession();

        CashMovement movement = session.addMovement(OWNER_ID, CashMovementType.WITHDRAWAL, new BigDecimal("15.5"),
                "Bank drop", AUTHORIZER_ID, MOVED_AT);

        assertThat(movement.getType()).isEqualTo(CashMovementType.WITHDRAWAL);
        assertThat(movement.getAmount()).isEqualTo(new BigDecimal("15.50"));
        assertThat(movement.getAuthorizedBy()).isEqualTo(AUTHORIZER_ID);
    }

    @Test
    @DisplayName("Rounds the movement amount half up to cents")
    void roundsMovementAmountHalfUp() {
        CashSession session = openSession();

        CashMovement movement = deposit(session, "10.005");

        assertThat(movement.getAmount()).isEqualTo(new BigDecimal("10.01"));
    }

    @Test
    @DisplayName("Rejects a zero movement with INVALID_MOVEMENT_AMOUNT")
    void rejectsZeroMovement() {
        CashSession session = openSession();

        assertThatThrownBy(() -> deposit(session, "0"))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_MOVEMENT_AMOUNT"));
    }

    @Test
    @DisplayName("Rejects a movement that rounds to zero with INVALID_MOVEMENT_AMOUNT")
    void rejectsMovementThatRoundsToZero() {
        CashSession session = openSession();

        assertThatThrownBy(() -> deposit(session, "0.004"))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_MOVEMENT_AMOUNT"));
    }

    @Test
    @DisplayName("Rejects a negative movement with INVALID_MOVEMENT_AMOUNT")
    void rejectsNegativeMovement() {
        CashSession session = openSession();

        assertThatThrownBy(() -> withdrawal(session, "-5"))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("INVALID_MOVEMENT_AMOUNT"));
    }

    @Test
    @DisplayName("Rejects a missing movement type")
    void rejectsNullType() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.addMovement(OWNER_ID, null, new BigDecimal("20"), "Change", null, MOVED_AT))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("type is required");
    }

    @Test
    @DisplayName("Rejects a missing movement amount")
    void rejectsNullAmount() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.addMovement(OWNER_ID, CashMovementType.DEPOSIT, null, "Change", null,
                MOVED_AT))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("amount is required");
    }

    @Test
    @DisplayName("Rejects a missing reason")
    void rejectsNullReason() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.addMovement(OWNER_ID, CashMovementType.DEPOSIT, new BigDecimal("20"), null,
                null, MOVED_AT))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("reason is required");
    }

    @Test
    @DisplayName("Rejects a missing movement time")
    void rejectsNullMovementTime() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.addMovement(OWNER_ID, CashMovementType.DEPOSIT, new BigDecimal("20"),
                "Change", null, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("movedAt is required");
    }

    @Test
    @DisplayName("Another cashier is rejected with SESSION_NOT_OWNED before the amount is checked")
    void otherCashierIsRejectedBeforeAmount() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.addMovement(OTHER_USER_ID, CashMovementType.DEPOSIT, new BigDecimal("-1"),
                "Change", null, MOVED_AT))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SESSION_NOT_OWNED"));
    }

    @Test
    @DisplayName("Rejects a movement on a closed session with SESSION_NOT_OPEN")
    void rejectsMovementOnClosedSession() {
        CashSession session = closedSession();

        assertThatThrownBy(() -> deposit(session, "20"))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SESSION_NOT_OPEN"));
    }

    @Test
    @DisplayName("Expected cash is the opening float with deposits and withdrawals, plus the cash collected")
    void expectedCashAddsDepositsSubtractsWithdrawalsAndAddsCollectedCash() {
        CashSession session = openSession();
        List<CashMovement> movements = List.of(deposit(session, "20.00"), withdrawal(session, "15.50"));

        Map<String, BigDecimal> expected = session.expectedByMethod(movements,
                Map.of(CASH, new BigDecimal("50.00"), CARD, new BigDecimal("80.00")));

        assertThat(expected).hasSize(2);
        assertThat(expected).containsEntry(CASH, new BigDecimal("154.50"));
        assertThat(expected).containsEntry(CARD, new BigDecimal("80.00"));
    }

    @Test
    @DisplayName("Expected cash without movements or cash collected is the opening float")
    void expectedCashWithoutMovementsIsOpeningFloat() {
        CashSession session = openSession();

        Map<String, BigDecimal> expected = session.expectedByMethod(List.of(), Map.of());

        assertThat(expected).hasSize(1);
        assertThat(expected).containsEntry(CASH, new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("Cash is always in the expected map, even when only other methods were collected")
    void cashIsAlwaysExpected() {
        CashSession session = openSession();

        Map<String, BigDecimal> expected = session.expectedByMethod(List.of(), Map.of(CARD, new BigDecimal("30")));

        assertThat(expected).hasSize(2);
        assertThat(expected).containsEntry(CASH, new BigDecimal("100.00"));
        assertThat(expected).containsEntry(CARD, new BigDecimal("30.00"));
    }

    @Test
    @DisplayName("Rounds each method's expected amount half up to cents, cash after adding the float")
    void expectedAmountsAreRoundedHalfUp() {
        CashSession session = openSession();

        Map<String, BigDecimal> expected = session.expectedByMethod(List.of(),
                Map.of(CARD, new BigDecimal("30.005"), CASH, new BigDecimal("0.005")));

        assertThat(expected).containsEntry(CARD, new BigDecimal("30.01"));
        assertThat(expected).containsEntry(CASH, new BigDecimal("100.01"));
    }

    @Test
    @DisplayName("A count equal to the expected amounts gives zero difference and count lines sorted by method")
    void closingWithExactCountHasZeroDifference() {
        CashSession session = openSession();
        Map<String, BigDecimal> expected = Map.of(CASH, new BigDecimal("154.50"), CARD, new BigDecimal("80.00"));

        session.close(OWNER_ID, expected, expected, null, CLOSED_AT);

        assertThat(session.getStatus()).isEqualTo(CashSessionStatus.CLOSED);
        assertThat(session.getClosedAt()).isEqualTo(CLOSED_AT);
        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("234.50"));
        assertThat(session.getCountedTotal()).isEqualTo(new BigDecimal("234.50"));
        assertThat(session.getDifference()).isEqualTo(new BigDecimal("0.00"));
        assertThat(session.getNotes()).isNull();
        assertThat(session.getCountDetail()).containsExactly(
                new CountLine(CARD, new BigDecimal("80.00"), new BigDecimal("80.00"), new BigDecimal("0.00")),
                new CountLine(CASH, new BigDecimal("154.50"), new BigDecimal("154.50"), new BigDecimal("0.00")));
    }

    @Test
    @DisplayName("A short count gives a negative difference")
    void shortCountGivesNegativeDifference() {
        CashSession session = openSession();

        session.close(OWNER_ID, Map.of(CASH, new BigDecimal("154.50")), Map.of(CASH, new BigDecimal("150.00")),
                "Short by 4.50, reported to the manager", CLOSED_AT);

        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("154.50"));
        assertThat(session.getCountedTotal()).isEqualTo(new BigDecimal("150.00"));
        assertThat(session.getDifference()).isEqualTo(new BigDecimal("-4.50"));
        assertThat(session.getCountDetail()).containsExactly(
                new CountLine(CASH, new BigDecimal("154.50"), new BigDecimal("150.00"), new BigDecimal("-4.50")));
        assertThat(session.getNotes()).isEqualTo("Short by 4.50, reported to the manager");
    }

    @Test
    @DisplayName("An over count gives a positive difference")
    void overCountGivesPositiveDifference() {
        CashSession session = openSession();

        session.close(OWNER_ID, Map.of(CASH, new BigDecimal("154.50")), Map.of(CASH, new BigDecimal("160.00")), null,
                CLOSED_AT);

        assertThat(session.getDifference()).isEqualTo(new BigDecimal("5.50"));
        assertThat(session.getCountDetail()).containsExactly(
                new CountLine(CASH, new BigDecimal("154.50"), new BigDecimal("160.00"), new BigDecimal("5.50")));
    }

    @Test
    @DisplayName("The total difference nets the method differences, while each count line keeps its own")
    void totalDifferenceNetsMethodDifferences() {
        CashSession session = openSession();

        session.close(OWNER_ID,
                Map.of(CASH, new BigDecimal("154.50"), CARD, new BigDecimal("80.00")),
                Map.of(CASH, new BigDecimal("150.00"), CARD, new BigDecimal("82.00")),
                null, CLOSED_AT);

        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("234.50"));
        assertThat(session.getCountedTotal()).isEqualTo(new BigDecimal("232.00"));
        assertThat(session.getDifference()).isEqualTo(new BigDecimal("-2.50"));
        assertThat(session.getCountDetail()).containsExactly(
                new CountLine(CARD, new BigDecimal("80.00"), new BigDecimal("82.00"), new BigDecimal("2.00")),
                new CountLine(CASH, new BigDecimal("154.50"), new BigDecimal("150.00"), new BigDecimal("-4.50")));
    }

    @Test
    @DisplayName("A counted method that was not expected is compared against zero")
    void countedMethodWithoutExpectedUsesZero() {
        CashSession session = openSession();

        session.close(OWNER_ID, Map.of(CASH, new BigDecimal("154.50")),
                Map.of(CASH, new BigDecimal("154.50"), CARD, new BigDecimal("10.00")), null, CLOSED_AT);

        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("154.50"));
        assertThat(session.getCountedTotal()).isEqualTo(new BigDecimal("164.50"));
        assertThat(session.getDifference()).isEqualTo(new BigDecimal("10.00"));
        assertThat(session.getCountDetail()).containsExactly(
                new CountLine(CARD, new BigDecimal("0.00"), new BigDecimal("10.00"), new BigDecimal("10.00")),
                new CountLine(CASH, new BigDecimal("154.50"), new BigDecimal("154.50"), new BigDecimal("0.00")));
    }

    @Test
    @DisplayName("An expected method that was not counted is compared against zero")
    void expectedMethodNotCountedUsesZero() {
        CashSession session = openSession();

        session.close(OWNER_ID,
                Map.of(CASH, new BigDecimal("154.50"), CARD, new BigDecimal("80.00")),
                Map.of(CASH, new BigDecimal("154.50")), null, CLOSED_AT);

        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("234.50"));
        assertThat(session.getCountedTotal()).isEqualTo(new BigDecimal("154.50"));
        assertThat(session.getDifference()).isEqualTo(new BigDecimal("-80.00"));
        assertThat(session.getCountDetail()).containsExactly(
                new CountLine(CARD, new BigDecimal("80.00"), new BigDecimal("0.00"), new BigDecimal("-80.00")),
                new CountLine(CASH, new BigDecimal("154.50"), new BigDecimal("154.50"), new BigDecimal("0.00")));
    }

    @Test
    @DisplayName("Rounds expected and counted amounts half up to cents before comparing them")
    void closingRoundsAmountsBeforeComparing() {
        CashSession session = openSession();

        session.close(OWNER_ID, Map.of(CASH, new BigDecimal("154.504")), Map.of(CASH, new BigDecimal("154.505")),
                null, CLOSED_AT);

        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("154.50"));
        assertThat(session.getCountedTotal()).isEqualTo(new BigDecimal("154.51"));
        assertThat(session.getDifference()).isEqualTo(new BigDecimal("0.01"));
        assertThat(session.getCountDetail()).containsExactly(
                new CountLine(CASH, new BigDecimal("154.50"), new BigDecimal("154.51"), new BigDecimal("0.01")));
    }

    @Test
    @DisplayName("Closing with no methods gives zero totals and an empty count detail")
    void closingWithNoMethodsGivesZeroTotals() {
        CashSession session = openSession();

        session.close(OWNER_ID, Map.of(), Map.of(), null, CLOSED_AT);

        assertThat(session.getStatus()).isEqualTo(CashSessionStatus.CLOSED);
        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(session.getCountedTotal()).isEqualTo(new BigDecimal("0.00"));
        assertThat(session.getDifference()).isEqualTo(new BigDecimal("0.00"));
        assertThat(session.getCountDetail()).isEmpty();
    }

    @Test
    @DisplayName("The count detail is returned as an unmodifiable copy")
    void countDetailIsUnmodifiable() {
        CashSession session = closedSession();

        assertThatThrownBy(() -> session.getCountDetail().add(
                new CountLine(CASH, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("Rejects a missing closing time")
    void rejectsNullClosingTime() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.close(OWNER_ID, Map.of(), Map.of(), null, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("closedAt is required");
    }

    @Test
    @DisplayName("Rejects a missing counted amount and keeps the session open")
    void rejectsNullCountedAmountAndStaysOpen() {
        CashSession session = openSession();
        Map<String, BigDecimal> counted = new HashMap<>();
        counted.put(CASH, null);

        assertThatThrownBy(() -> session.close(OWNER_ID, Map.of(CASH, new BigDecimal("154.50")), counted, null,
                CLOSED_AT))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("amount is required");
        assertThat(session.getStatus()).isEqualTo(CashSessionStatus.OPEN);
        assertThat(session.getClosedAt()).isNull();
    }

    @Test
    @DisplayName("Another cashier cannot close the session, which stays open")
    void otherCashierCannotClose() {
        CashSession session = openSession();

        assertThatThrownBy(() -> session.close(OTHER_USER_ID, Map.of(), Map.of(), null, CLOSED_AT))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SESSION_NOT_OWNED"));
        assertThat(session.getStatus()).isEqualTo(CashSessionStatus.OPEN);
        assertThat(session.getClosedAt()).isNull();
    }

    @Test
    @DisplayName("Closing a session twice is rejected with SESSION_NOT_OPEN and keeps the first closing")
    void closingTwiceIsRejected() {
        CashSession session = openSession();
        session.close(OWNER_ID, Map.of(CASH, new BigDecimal("100.00")), Map.of(CASH, new BigDecimal("100.00")), null,
                CLOSED_AT);

        assertThatThrownBy(() -> session.close(OWNER_ID, Map.of(CASH, new BigDecimal("5.00")),
                Map.of(CASH, new BigDecimal("5.00")), null, CLOSED_AT.plusSeconds(60)))
                .isInstanceOfSatisfying(BusinessRuleException.class,
                        e -> assertThat(e.getCode()).isEqualTo("SESSION_NOT_OPEN"));
        assertThat(session.getClosedAt()).isEqualTo(CLOSED_AT);
        assertThat(session.getExpectedTotal()).isEqualTo(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("Rounds money half up to two decimals")
    void moneyRoundsHalfUpToTwoDecimals() {
        assertThat(CashSession.money(new BigDecimal("1.004"))).isEqualTo(new BigDecimal("1.00"));
        assertThat(CashSession.money(new BigDecimal("1.005"))).isEqualTo(new BigDecimal("1.01"));
        assertThat(CashSession.money(new BigDecimal("-1.005"))).isEqualTo(new BigDecimal("-1.01"));
        assertThat(CashSession.money(new BigDecimal("2"))).isEqualTo(new BigDecimal("2.00"));
    }

    @Test
    @DisplayName("Rejects a missing amount when rounding money")
    void moneyRejectsNull() {
        assertThatThrownBy(() -> CashSession.money(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("amount is required");
    }

    private static CashSession openSession() {
        return openSession("100.00");
    }

    private static CashSession openSession(String floatAmount) {
        CashSession session = CashSession.open(REGISTER_ID, OWNER_ID, new BigDecimal(floatAmount), OPENED_AT);
        ReflectionTestUtils.setField(session, "id", SESSION_ID);
        return session;
    }

    private static CashSession closedSession() {
        CashSession session = openSession();
        session.close(OWNER_ID, Map.of(), Map.of(), null, CLOSED_AT);
        return session;
    }

    private static CashMovement deposit(CashSession session, String amount) {
        return session.addMovement(OWNER_ID, CashMovementType.DEPOSIT, new BigDecimal(amount), "Change", null,
                MOVED_AT);
    }

    private static CashMovement withdrawal(CashSession session, String amount) {
        return session.addMovement(OWNER_ID, CashMovementType.WITHDRAWAL, new BigDecimal(amount), "Bank drop",
                AUTHORIZER_ID, MOVED_AT);
    }
}
