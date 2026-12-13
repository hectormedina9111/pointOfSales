import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection } from '@angular/core';
import { of } from 'rxjs';

import { CreditNoteLookupView, CreditNotesApi } from '../../../core/api/credit-notes-api';
import { Page } from '../../../core/api/page';
import { PaymentMethodView, PaymentMethodsApi } from '../../../core/api/payment-methods-api';
import { TranslationService } from '../../../core/i18n/translation.service';
import { NewPayment } from './payment-math';
import { PaymentEntryFormComponent } from './payment-entry-form';

const translationStub = {
  translate: (key: string) => key,
  has: () => false,
};

function method(code: string, name: string, overrides: Partial<PaymentMethodView> = {}): PaymentMethodView {
  return { id: 1, code, name, requiresReference: false, allowsChange: false, active: true, ...overrides };
}

const METHODS: PaymentMethodView[] = [
  method('CASH', 'Cash', { allowsChange: true }),
  method('CARD', 'Card'),
  method('TRANSFER', 'Transfer', { requiresReference: true }),
  method('CREDIT_NOTE', 'Credit note'),
];

function methodPage(rows: readonly PaymentMethodView[]): Page<PaymentMethodView> {
  return { content: rows, page: 0, size: 200, totalElements: rows.length, totalPages: 1 };
}

function note(overrides: Partial<CreditNoteLookupView> = {}): CreditNoteLookupView {
  return { id: 1, number: 'CN-1', customerId: 7, customerName: 'Ana', amount: 100, balance: 50, status: 'ACTIVE', ...overrides };
}

describe('PaymentEntryFormComponent', () => {
  let fixture: ComponentFixture<PaymentEntryFormComponent>;
  let paymentMethods: { list: ReturnType<typeof vi.fn> };
  let creditNotes: { lookup: ReturnType<typeof vi.fn> };

  const root = (): HTMLElement => fixture.nativeElement as HTMLElement;
  const field = <T extends HTMLElement>(selector: string): T => {
    const element = root().querySelector<T>(selector);
    if (element === null) {
      throw new Error(`Missing element ${selector}`);
    }
    return element;
  };

  function type(selector: string, value: string): void {
    const element = field<HTMLInputElement>(selector);
    element.value = value;
    element.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  function choose(code: string): void {
    const select = field<HTMLSelectElement>('#checkout-pay-method');
    select.value = code;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
  }

  function submit(): void {
    field<HTMLFormElement>('form').dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  }

  function warningText(): string {
    return root().querySelector('.alert-warning')?.textContent?.trim() ?? '';
  }

  function setup(pendingCents: number, usedCreditNoteNumbers: readonly string[] = []): void {
    fixture.componentRef.setInput('pendingCents', pendingCents);
    fixture.componentRef.setInput('currency', null);
    fixture.componentRef.setInput('usedCreditNoteNumbers', usedCreditNoteNumbers);
    fixture.detectChanges();
    fixture.detectChanges();
  }

  beforeEach(() => {
    paymentMethods = { list: vi.fn(() => of(methodPage(METHODS))) };
    creditNotes = { lookup: vi.fn(() => of(note())) };

    TestBed.configureTestingModule({
      imports: [PaymentEntryFormComponent],
      providers: [
        provideZonelessChangeDetection(),
        { provide: TranslationService, useValue: translationStub },
        { provide: PaymentMethodsApi, useValue: paymentMethods },
        { provide: CreditNotesApi, useValue: creditNotes },
      ],
    });
    fixture = TestBed.createComponent(PaymentEntryFormComponent);
  });

  it('loads the active payment methods into the method list', () => {
    setup(29000);

    expect(paymentMethods.list).toHaveBeenCalledWith(expect.objectContaining({ page: 0 }), true);
    const options = Array.from(root().querySelectorAll('#checkout-pay-method option')).map((option) => option.textContent?.trim());
    expect(options).toEqual(['common.select', 'Cash', 'Card', 'Transfer', 'Credit note']);
  });

  it('proposes the pending amount as the amount of the new payment', () => {
    setup(29000);

    expect(field<HTMLInputElement>('#checkout-pay-amount').value).toBe('290.00');
  });

  it('emits the payment with the cash received and clears the form for the next one', () => {
    setup(29000);
    const added = vi.fn<(payment: NewPayment) => void>();
    fixture.componentInstance.added.subscribe(added);

    choose('CASH');
    type('#checkout-pay-amount', '300.00');
    type('#checkout-pay-received', '300.00');
    submit();

    expect(added).toHaveBeenCalledExactlyOnceWith({
      methodName: 'Cash',
      request: {
        paymentMethodCode: 'CASH',
        amount: '290.00',
        amountReceived: '300.00',
        reference: null,
        cardLast4: null,
        creditNoteNumber: null,
      },
    });
    expect(field<HTMLSelectElement>('#checkout-pay-method').value).toBe('');
    expect(field<HTMLInputElement>('#checkout-pay-amount').value).toBe('0.00');
  });

  it('does not emit a card payment above the pending amount', () => {
    setup(29000);
    const added = vi.fn();
    fixture.componentInstance.added.subscribe(added);

    choose('CARD');
    type('#checkout-pay-amount', '300.00');
    submit();

    expect(added).not.toHaveBeenCalled();
    expect(warningText()).toBe('sales.checkout.amountExceedsPending');
  });

  it('does not emit without a payment method and marks the method as invalid', () => {
    setup(29000);
    const added = vi.fn();
    fixture.componentInstance.added.subscribe(added);

    submit();

    expect(added).not.toHaveBeenCalled();
    expect(field<HTMLSelectElement>('#checkout-pay-method').classList.contains('is-invalid')).toBe(true);
  });

  it('asks for a reference only when the method needs one, and sends it trimmed', () => {
    setup(29000);
    const added = vi.fn<(payment: NewPayment) => void>();
    fixture.componentInstance.added.subscribe(added);

    choose('TRANSFER');
    expect(root().querySelector('#checkout-pay-reference')).not.toBeNull();
    expect(root().querySelector('#checkout-pay-received')).toBeNull();

    type('#checkout-pay-reference', '   ');
    submit();
    expect(added).not.toHaveBeenCalled();
    expect(warningText()).toBe('sales.checkout.referenceRequired');

    type('#checkout-pay-reference', '  REF-9  ');
    submit();
    expect(added.mock.calls[0]?.[0].request.reference).toBe('REF-9');
  });

  it('sends the four card digits only for a card payment', () => {
    setup(29000);
    const added = vi.fn<(payment: NewPayment) => void>();
    fixture.componentInstance.added.subscribe(added);

    choose('CARD');
    type('#checkout-pay-card', '12');
    submit();
    expect(added).not.toHaveBeenCalled();

    type('#checkout-pay-card', '1234');
    submit();
    expect(added.mock.calls[0]?.[0].request).toEqual(expect.objectContaining({ paymentMethodCode: 'CARD', cardLast4: '1234' }));
  });

  it('requires a credit note lookup before adding and then proposes the smaller of balance and pending', () => {
    setup(29000);
    const added = vi.fn<(payment: NewPayment) => void>();
    fixture.componentInstance.added.subscribe(added);

    choose('CREDIT_NOTE');
    type('#checkout-pay-credit-note', 'CN-1');
    submit();
    expect(added).not.toHaveBeenCalled();
    expect(warningText()).toBe('sales.checkout.creditNote.lookupRequired');

    const check = root().querySelector<HTMLButtonElement>('.input-group button');
    check?.click();
    fixture.detectChanges();

    expect(creditNotes.lookup).toHaveBeenCalledWith('CN-1');
    expect(field<HTMLInputElement>('#checkout-pay-amount').value).toBe('50.00');
    expect(root().querySelector('[data-testid="credit-note-balance"]')?.textContent).toContain('sales.checkout.creditNote.balance');

    submit();
    expect(added.mock.calls[0]?.[0]).toEqual({
      methodName: 'Credit note',
      request: {
        paymentMethodCode: 'CREDIT_NOTE',
        amount: '50.00',
        amountReceived: null,
        reference: null,
        cardLast4: null,
        creditNoteNumber: 'CN-1',
      },
    });
  });

  it('does not emit a credit note that the sale already uses', () => {
    setup(29000, ['CN-1']);
    const added = vi.fn();
    fixture.componentInstance.added.subscribe(added);

    choose('CREDIT_NOTE');
    type('#checkout-pay-credit-note', 'CN-1');
    root().querySelector<HTMLButtonElement>('.input-group button')?.click();
    fixture.detectChanges();
    submit();

    expect(added).not.toHaveBeenCalled();
    expect(warningText()).toBe('error.DUPLICATE_CREDIT_NOTE_PAYMENT');
  });
});
