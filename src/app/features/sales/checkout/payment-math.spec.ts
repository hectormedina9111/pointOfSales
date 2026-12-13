import { CreditNoteLookupView } from '../../../core/api/credit-notes-api';
import { PaymentRequest } from '../../../core/api/sales-api';
import {
  CreditNoteCheck,
  PaymentInput,
  PaymentMethodRules,
  applyToPending,
  canConfirmPayments,
  changeOf,
  creditNotePaymentError,
  creditNoteSuggestedAmount,
  isCreditNoteMethod,
  paidOf,
  paymentError,
  pendingOf,
  suggestedAmount,
  toPaymentRequest,
} from './payment-math';

const CASH: PaymentMethodRules = { code: 'CASH', requiresReference: false, allowsChange: true };
const CARD: PaymentMethodRules = { code: 'CARD', requiresReference: false, allowsChange: false };
const TRANSFER: PaymentMethodRules = { code: 'TRANSFER', requiresReference: true, allowsChange: false };
const CREDIT_NOTE: PaymentMethodRules = { code: 'CREDIT_NOTE', requiresReference: false, allowsChange: false };

function input(overrides: Partial<PaymentInput> = {}): PaymentInput {
  return { amount: '', amountReceived: '', reference: '', cardLast4: '', creditNoteNumber: '', ...overrides };
}

function payment(overrides: Partial<PaymentRequest> = {}): PaymentRequest {
  return {
    paymentMethodCode: 'CASH',
    amount: '0.00',
    amountReceived: null,
    reference: null,
    cardLast4: null,
    creditNoteNumber: null,
    ...overrides,
  };
}

function note(overrides: Partial<CreditNoteLookupView> = {}): CreditNoteLookupView {
  return {
    id: 1,
    number: 'CN-1',
    customerId: 7,
    customerName: 'Ana',
    amount: 100,
    balance: 50,
    status: 'ACTIVE',
    ...overrides,
  };
}

function check(number: string, overrides: Partial<CreditNoteLookupView> = {}): CreditNoteCheck {
  return { requestedNumber: number, note: note({ number, ...overrides }) };
}

describe('payment-math', () => {
  describe('paidOf', () => {
    it('is zero when there are no payments', () => {
      expect(paidOf([])).toBe(0);
    });

    it('converts a single amount to cents', () => {
      expect(paidOf([payment({ amount: '290.00' })])).toBe(29000);
    });

    it('sums mixed cash and card payments exactly', () => {
      expect(paidOf([payment({ amount: '200.00' }), payment({ paymentMethodCode: 'CARD', amount: '90.00' })])).toBe(
        29000,
      );
    });

    it('adds decimal amounts without floating point drift', () => {
      expect(paidOf([payment({ amount: '0.10' }), payment({ amount: '0.20' })])).toBe(30);
    });

    it('counts the applied amount, not the amount received', () => {
      expect(paidOf([payment({ amount: '290.00', amountReceived: '300.00' })])).toBe(29000);
    });

    it('ignores surrounding spaces in the amount', () => {
      expect(paidOf([payment({ amount: ' 12.5 ' })])).toBe(1250);
    });

    it('counts an unparseable amount as zero', () => {
      expect(paidOf([payment({ amount: 'abc' }), payment({ amount: '1.00' })])).toBe(100);
    });
  });

  describe('changeOf', () => {
    it('is zero when there are no payments', () => {
      expect(changeOf([])).toBe(0);
    });

    it('gives the difference when cash is received above the amount', () => {
      expect(changeOf([payment({ amount: '290.00', amountReceived: '300.00' })])).toBe(1000);
    });

    it('is zero when the received amount equals the applied amount', () => {
      expect(changeOf([payment({ amount: '290.00', amountReceived: '290.00' })])).toBe(0);
    });

    it('is zero for a payment without a received amount (card)', () => {
      expect(changeOf([payment({ paymentMethodCode: 'CARD', amount: '290.00', amountReceived: null })])).toBe(0);
    });

    it('is zero when the received amount is below the applied amount', () => {
      expect(changeOf([payment({ amount: '290.00', amountReceived: '250.00' })])).toBe(0);
    });

    it('treats an empty received text as no extra cash', () => {
      expect(changeOf([payment({ amount: '290.00', amountReceived: '' })])).toBe(0);
    });

    it('sums change across several cash payments', () => {
      expect(
        changeOf([
          payment({ amount: '290.00', amountReceived: '300.00' }),
          payment({ amount: '50.00', amountReceived: '100.00' }),
        ]),
      ).toBe(6000);
    });

    it('does not net a shortfall in one payment against change in another', () => {
      expect(
        changeOf([
          payment({ amount: '100.00', amountReceived: '200.00' }),
          payment({ amount: '50.00', amountReceived: '40.00' }),
        ]),
      ).toBe(10000);
    });

    it('returns a one-cent change exactly', () => {
      expect(changeOf([payment({ amount: '99.99', amountReceived: '100.00' })])).toBe(1);
    });
  });

  describe('pendingOf', () => {
    it('equals the total when nothing is paid', () => {
      expect(pendingOf(29000, [])).toBe(29000);
    });

    it('is zero when the payments match the total', () => {
      expect(pendingOf(29000, [payment({ amount: '290.00' })])).toBe(0);
    });

    it('is negative when the payments exceed the total', () => {
      expect(pendingOf(29000, [payment({ amount: '300.00' })])).toBe(-1000);
    });

    it('subtracts a partial payment', () => {
      expect(pendingOf(29000, [payment({ amount: '100.50' })])).toBe(18950);
    });

    it('handles a one-cent remainder', () => {
      expect(pendingOf(1, [payment({ amount: '0.00' })])).toBe(1);
    });
  });

  describe('canConfirmPayments', () => {
    it('is false without any payment, even when the total is zero', () => {
      expect(canConfirmPayments(0, [])).toBe(false);
    });

    it('is false while payments leave a balance', () => {
      expect(canConfirmPayments(29000, [payment({ amount: '289.99' })])).toBe(false);
    });

    it('is false when payments overpay the total', () => {
      expect(canConfirmPayments(29000, [payment({ amount: '290.01' })])).toBe(false);
    });

    it('is true when a single payment matches the total', () => {
      expect(canConfirmPayments(29000, [payment({ amount: '290.00' })])).toBe(true);
    });

    it('is true when mixed payments add up to the total', () => {
      expect(
        canConfirmPayments(29000, [payment({ amount: '200.00' }), payment({ paymentMethodCode: 'CARD', amount: '90.00' })]),
      ).toBe(true);
    });

    it('is true for decimal payments that sum exactly to the total', () => {
      expect(canConfirmPayments(30, [payment({ amount: '0.10' }), payment({ amount: '0.20' })])).toBe(true);
    });

    it('does not count the received cash as payment', () => {
      expect(canConfirmPayments(29000, [payment({ amount: '290.00', amountReceived: '300.00' })])).toBe(true);
    });
  });

  describe('suggestedAmount', () => {
    it('proposes the pending amount with two decimals', () => {
      expect(suggestedAmount(29000)).toBe('290.00');
    });

    it('proposes one cent as 0.01', () => {
      expect(suggestedAmount(1)).toBe('0.01');
    });

    it('proposes zero when nothing is pending', () => {
      expect(suggestedAmount(0)).toBe('0.00');
    });

    it('never proposes a negative amount', () => {
      expect(suggestedAmount(-1000)).toBe('0.00');
    });

    it('keeps thousands as plain digits', () => {
      expect(suggestedAmount(100000000)).toBe('1000000.00');
    });
  });

  describe('isCreditNoteMethod', () => {
    it('is true only for the CREDIT_NOTE code', () => {
      expect(isCreditNoteMethod('CREDIT_NOTE')).toBe(true);
    });

    it('is false for other methods', () => {
      expect(isCreditNoteMethod('CASH')).toBe(false);
      expect(isCreditNoteMethod('CARD')).toBe(false);
    });

    it('is case sensitive', () => {
      expect(isCreditNoteMethod('credit_note')).toBe(false);
    });
  });

  describe('creditNoteSuggestedAmount', () => {
    it('proposes the balance when it is below the pending amount', () => {
      expect(creditNoteSuggestedAmount(50, 29000)).toBe('50.00');
    });

    it('proposes the pending amount when it is below the balance', () => {
      expect(creditNoteSuggestedAmount(500, 29000)).toBe('290.00');
    });

    it('proposes zero for an empty balance', () => {
      expect(creditNoteSuggestedAmount(0, 29000)).toBe('0.00');
    });

    it('proposes zero when nothing is pending', () => {
      expect(creditNoteSuggestedAmount(50, -1000)).toBe('0.00');
    });

    it('keeps cents from a balance with decimals', () => {
      expect(creditNoteSuggestedAmount(12.34, 29000)).toBe('12.34');
    });
  });

  describe('creditNotePaymentError', () => {
    const usable = check('CN-1');

    it('rejects an empty amount', () => {
      expect(creditNotePaymentError(input({ amount: '', creditNoteNumber: 'CN-1' }), usable, [], 29000)).toBe(
        'error.INVALID_PAYMENT_AMOUNT',
      );
    });

    it('rejects a zero amount', () => {
      expect(creditNotePaymentError(input({ amount: '0.00', creditNoteNumber: 'CN-1' }), usable, [], 29000)).toBe(
        'error.INVALID_PAYMENT_AMOUNT',
      );
    });

    it('rejects an amount when nothing is pending', () => {
      expect(creditNotePaymentError(input({ amount: '10.00', creditNoteNumber: 'CN-1' }), usable, [], 0)).toBe(
        'sales.checkout.nothingPending',
      );
    });

    it('rejects an amount above the pending amount', () => {
      expect(creditNotePaymentError(input({ amount: '300.00', creditNoteNumber: 'CN-1' }), usable, [], 29000)).toBe(
        'sales.checkout.amountExceedsPending',
      );
    });

    it('requires a credit note number', () => {
      expect(creditNotePaymentError(input({ amount: '10.00', creditNoteNumber: '' }), usable, [], 29000)).toBe(
        'error.CREDIT_NOTE_NUMBER_REQUIRED',
      );
    });

    it('treats a number of only spaces as missing', () => {
      expect(creditNotePaymentError(input({ amount: '10.00', creditNoteNumber: '   ' }), usable, [], 29000)).toBe(
        'error.CREDIT_NOTE_NUMBER_REQUIRED',
      );
    });

    it('requires a lookup before the payment', () => {
      expect(creditNotePaymentError(input({ amount: '10.00', creditNoteNumber: 'CN-1' }), null, [], 29000)).toBe(
        'sales.checkout.creditNote.lookupRequired',
      );
    });

    it('requires a new lookup when the number changed after searching', () => {
      expect(creditNotePaymentError(input({ amount: '10.00', creditNoteNumber: 'CN-2' }), usable, [], 29000)).toBe(
        'sales.checkout.creditNote.lookupRequired',
      );
    });

    it('rejects a note that is already used', () => {
      expect(
        creditNotePaymentError(input({ amount: '10.00', creditNoteNumber: 'CN-1' }), check('CN-1', { status: 'USED' }), [], 29000),
      ).toBe('sales.checkout.creditNote.used');
    });

    it('rejects a note already applied in the same sale', () => {
      expect(creditNotePaymentError(input({ amount: '10.00', creditNoteNumber: 'CN-1' }), usable, ['CN-1'], 29000)).toBe(
        'error.DUPLICATE_CREDIT_NOTE_PAYMENT',
      );
    });

    it('rejects an amount above the note balance', () => {
      expect(creditNotePaymentError(input({ amount: '50.01', creditNoteNumber: 'CN-1' }), usable, [], 29000)).toBe(
        'error.CREDIT_NOTE_INSUFFICIENT_BALANCE',
      );
    });

    it('accepts an amount equal to the note balance', () => {
      expect(creditNotePaymentError(input({ amount: '50.00', creditNoteNumber: 'CN-1' }), usable, [], 29000)).toBeNull();
    });

    it('accepts a valid note payment', () => {
      expect(creditNotePaymentError(input({ amount: '20.00', creditNoteNumber: 'CN-1' }), usable, ['CN-9'], 29000)).toBeNull();
    });

    it('matches the trimmed number against the lookup', () => {
      expect(creditNotePaymentError(input({ amount: '20.00', creditNoteNumber: '  CN-1 ' }), usable, [], 29000)).toBeNull();
    });

    it('reports the amount above pending before a missing lookup', () => {
      expect(creditNotePaymentError(input({ amount: '300.00', creditNoteNumber: 'CN-1' }), null, [], 29000)).toBe(
        'sales.checkout.amountExceedsPending',
      );
    });
  });

  describe('applyToPending', () => {
    it('returns the same input when the amount is within the pending amount', () => {
      const original = input({ amount: '100.00' });
      expect(applyToPending(original, CASH, 29000)).toBe(original);
    });

    it('caps a cash amount at the pending amount and keeps the excess as received', () => {
      expect(applyToPending(input({ amount: '300.00' }), CASH, 29000)).toEqual(
        expect.objectContaining({ amount: '290.00', amountReceived: '300.00' }),
      );
    });

    it('keeps a larger amount received that the cashier typed', () => {
      expect(applyToPending(input({ amount: '300.00', amountReceived: '350.00' }), CASH, 29000)).toEqual(
        expect.objectContaining({ amount: '290.00', amountReceived: '350.00' }),
      );
    });

    it('does not adjust an overpayment for a method without change', () => {
      const original = input({ amount: '300.00' });
      expect(applyToPending(original, CARD, 29000)).toBe(original);
    });

    it('does not adjust when nothing is pending', () => {
      const original = input({ amount: '10.00' });
      expect(applyToPending(original, CASH, 0)).toBe(original);
    });

    it('leaves an unparseable amount untouched', () => {
      const original = input({ amount: 'abc' });
      expect(applyToPending(original, CASH, 29000)).toBe(original);
    });

    it('keeps the other fields when it adjusts the amount', () => {
      expect(applyToPending(input({ amount: '300.00', reference: 'R-1', cardLast4: '1234' }), CASH, 29000)).toEqual(
        expect.objectContaining({ reference: 'R-1', cardLast4: '1234' }),
      );
    });
  });

  describe('paymentError', () => {
    it('rejects an empty amount', () => {
      expect(paymentError(input({ amount: '' }), CASH, 29000)).toBe('error.INVALID_PAYMENT_AMOUNT');
    });

    it('rejects a zero amount', () => {
      expect(paymentError(input({ amount: '0' }), CASH, 29000)).toBe('error.INVALID_PAYMENT_AMOUNT');
    });

    it('rejects an amount with three decimals', () => {
      expect(paymentError(input({ amount: '1.234' }), CASH, 29000)).toBe('error.INVALID_PAYMENT_AMOUNT');
    });

    it('rejects a payment when nothing is pending', () => {
      expect(paymentError(input({ amount: '1.00' }), CASH, 0)).toBe('sales.checkout.nothingPending');
    });

    it('rejects a card amount above the pending amount (no overpay by card)', () => {
      expect(paymentError(input({ amount: '300.00' }), CARD, 29000)).toBe('sales.checkout.amountExceedsPending');
    });

    it('accepts an amount equal to the pending amount', () => {
      expect(paymentError(input({ amount: '290.00' }), CARD, 29000)).toBeNull();
    });

    it('requires a reference when the method needs one', () => {
      expect(paymentError(input({ amount: '10.00', reference: '   ' }), TRANSFER, 29000)).toBe(
        'sales.checkout.referenceRequired',
      );
    });

    it('accepts a reference when the method needs one', () => {
      expect(paymentError(input({ amount: '10.00', reference: 'REF-1' }), TRANSFER, 29000)).toBeNull();
    });

    it('does not require a reference from a method that does not need one', () => {
      expect(paymentError(input({ amount: '10.00', reference: '' }), CARD, 29000)).toBeNull();
    });

    it('rejects a received amount below the applied amount for cash', () => {
      expect(paymentError(input({ amount: '290.00', amountReceived: '289.99' }), CASH, 29000)).toBe(
        'error.AMOUNT_RECEIVED_TOO_LOW',
      );
    });

    it('accepts a received amount equal to the applied amount for cash', () => {
      expect(paymentError(input({ amount: '290.00', amountReceived: '290.00' }), CASH, 29000)).toBeNull();
    });

    it('accepts an empty received amount for cash', () => {
      expect(paymentError(input({ amount: '290.00', amountReceived: '' }), CASH, 29000)).toBeNull();
    });

    it('does not check the received amount for a method without change', () => {
      expect(paymentError(input({ amount: '100.00', amountReceived: '1.00' }), CARD, 29000)).toBeNull();
    });

    it('reports an overpayment before a missing reference', () => {
      expect(paymentError(input({ amount: '300.00', reference: '' }), TRANSFER, 29000)).toBe(
        'sales.checkout.amountExceedsPending',
      );
    });
  });

  describe('toPaymentRequest', () => {
    it('sends the trimmed amount and repeats it as received when none was typed', () => {
      expect(toPaymentRequest(input({ amount: ' 290.00 ' }), CASH)).toEqual({
        paymentMethodCode: 'CASH',
        amount: '290.00',
        amountReceived: '290.00',
        reference: null,
        cardLast4: null,
        creditNoteNumber: null,
      });
    });

    it('sends the typed received amount for cash', () => {
      expect(toPaymentRequest(input({ amount: '290.00', amountReceived: '300.00' }), CASH).amountReceived).toBe('300.00');
    });

    it('sends no received amount for a method without change', () => {
      expect(toPaymentRequest(input({ amount: '290.00', amountReceived: '300.00' }), CARD).amountReceived).toBeNull();
    });

    it('sends the trimmed reference only when the method needs one', () => {
      expect(toPaymentRequest(input({ amount: '10.00', reference: '  REF-1  ' }), TRANSFER).reference).toBe('REF-1');
      expect(toPaymentRequest(input({ amount: '10.00', reference: 'REF-1' }), CARD).reference).toBeNull();
    });

    it('sends the four card digits only for CARD', () => {
      expect(toPaymentRequest(input({ amount: '10.00', cardLast4: '1234' }), CARD).cardLast4).toBe('1234');
      expect(toPaymentRequest(input({ amount: '10.00', cardLast4: '1234' }), CASH).cardLast4).toBeNull();
    });

    it('sends null for a card without digits typed', () => {
      expect(toPaymentRequest(input({ amount: '10.00', cardLast4: '   ' }), CARD).cardLast4).toBeNull();
    });

    it('sends the trimmed credit note number only for CREDIT_NOTE', () => {
      expect(toPaymentRequest(input({ amount: '10.00', creditNoteNumber: '  CN-1 ' }), CREDIT_NOTE).creditNoteNumber).toBe(
        'CN-1',
      );
      expect(toPaymentRequest(input({ amount: '10.00', creditNoteNumber: 'CN-1' }), CASH).creditNoteNumber).toBeNull();
    });
  });
});
