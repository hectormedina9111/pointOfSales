import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideZonelessChangeDetection } from '@angular/core';

import { TranslationService } from '../../../core/i18n/translation.service';
import { AddedPayment } from './payment-math';
import { PaymentListComponent } from './payment-list';

/** Traducción de prueba: devuelve la clave y los parámetros, para comprobar qué se pidió. */
const translationStub = {
  translate: (key: string, params?: Record<string, string | number>) =>
    params ? `${key} ${JSON.stringify(params)}` : key,
  has: () => false,
};

function added(key: number, overrides: Partial<AddedPayment> & { amount?: string } = {}): AddedPayment {
  const { amount = '290.00', ...rest } = overrides;
  return {
    key,
    methodName: 'Cash',
    request: {
      paymentMethodCode: 'CASH',
      amount,
      amountReceived: amount,
      reference: null,
      cardLast4: null,
      creditNoteNumber: null,
    },
    ...rest,
  };
}

describe('PaymentListComponent', () => {
  let fixture: ComponentFixture<PaymentListComponent>;

  function render(
    payments: readonly AddedPayment[],
    totals: { total: number; paid: number; pending: number; change: number },
  ): void {
    fixture.componentRef.setInput('payments', payments);
    fixture.componentRef.setInput('totalCents', totals.total);
    fixture.componentRef.setInput('paidCents', totals.paid);
    fixture.componentRef.setInput('pendingCents', totals.pending);
    fixture.componentRef.setInput('changeCents', totals.change);
    fixture.componentRef.setInput('currency', null);
    fixture.detectChanges();
  }

  function text(testId: string): string {
    return (fixture.nativeElement as HTMLElement).querySelector(`[data-testid="${testId}"]`)?.textContent?.trim() ?? '';
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [PaymentListComponent],
      providers: [provideZonelessChangeDetection(), { provide: TranslationService, useValue: translationStub }],
    });
    fixture = TestBed.createComponent(PaymentListComponent);
  });

  it('shows the total, paid, pending and change amounts with two decimals', () => {
    render([added(1)], { total: 29000, paid: 29000, pending: 0, change: 0 });

    expect(text('checkout-total')).toBe('290.00');
    expect(text('paid-amount')).toBe('290.00');
    expect(text('pending-amount')).toBe('0.00');
    expect(text('change-amount')).toBe('0.00');
  });

  it('shows a negative pending amount as overpaid, with the warning colour', () => {
    render([added(1, { amount: '300.00' })], { total: 29000, paid: 30000, pending: -1000, change: 1000 });

    const pending = (fixture.nativeElement as HTMLElement).querySelector('[data-testid="pending-amount"]');
    expect(text('pending-amount')).toBe('-10.00');
    expect(pending?.classList.contains('text-warning')).toBe(true);
    expect(text('change-amount')).toBe('10.00');
  });

  it('shows a positive pending amount in danger colour', () => {
    render([], { total: 29000, paid: 0, pending: 29000, change: 0 });

    const pending = (fixture.nativeElement as HTMLElement).querySelector('[data-testid="pending-amount"]');
    expect(pending?.classList.contains('text-danger')).toBe(true);
  });

  it('shows the empty message and no table when there are no payments', () => {
    render([], { total: 29000, paid: 0, pending: 29000, change: 0 });

    const root = fixture.nativeElement as HTMLElement;
    expect(root.textContent).toContain('sales.checkout.payment.none');
    expect(root.querySelector('table')).toBeNull();
  });

  it('lists each payment with its method, amount, reference, credit note and card digits', () => {
    render(
      [
        added(1, { methodName: 'Transfer', amount: '100.00' }),
        added(2, {
          methodName: 'Credit note',
          amount: '50.00',
          request: {
            paymentMethodCode: 'CREDIT_NOTE',
            amount: '50.00',
            amountReceived: null,
            reference: 'REF-7',
            cardLast4: null,
            creditNoteNumber: 'CN-1',
          },
        }),
        added(3, {
          methodName: 'Card',
          amount: '140.00',
          request: {
            paymentMethodCode: 'CARD',
            amount: '140.00',
            amountReceived: null,
            reference: null,
            cardLast4: '1234',
            creditNoteNumber: null,
          },
        }),
      ],
      { total: 29000, paid: 29000, pending: 0, change: 0 },
    );

    const root = fixture.nativeElement as HTMLElement;
    const rows = root.querySelectorAll('tbody tr');
    expect(rows.length).toBe(3);
    expect(rows[0].textContent).toContain('Transfer');
    expect(rows[0].textContent).toContain('100.00');
    expect(rows[1].textContent).toContain('REF-7');
    expect(rows[1].textContent).toContain('sales.checkout.creditNote.applied {"number":"CN-1"}');
    expect(rows[2].textContent).toContain('sales.ticket.cardEnding {"last4":"1234"}');
    expect(rows[2].textContent).toContain('140.00');
  });

  it('offers only a delete button per payment, with no way to edit a payment', () => {
    render([added(1), added(2)], { total: 58000, paid: 58000, pending: 0, change: 0 });

    const root = fixture.nativeElement as HTMLElement;
    expect(root.querySelectorAll('input, select, textarea').length).toBe(0);

    const buttons = Array.from(root.querySelectorAll('button'));
    expect(buttons.length).toBe(2);
    expect(buttons.every((button) => button.textContent?.trim() === 'common.delete')).toBe(true);
  });

  it('emits the key of the payment whose delete button is pressed', () => {
    render([added(4), added(9)], { total: 58000, paid: 58000, pending: 0, change: 0 });
    const removed = vi.fn();
    fixture.componentInstance.removed.subscribe(removed);

    const secondRowButton = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('tbody button')[1];
    secondRowButton.click();

    expect(removed).toHaveBeenCalledExactlyOnceWith(9);
  });
});
