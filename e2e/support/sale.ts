import { expect, Page } from '@playwright/test';

import { NodeApi } from './api';
import { t } from './i18n';
import { selectOptionContaining } from './pages';

/** Opens the cash session of a register on the "My cash" screen, step by step. */
export async function openCashSession(page: Page, webUrl: string, registerName: string, amount: string): Promise<void> {
  await page.goto(`${webUrl}/cash/session`);
  await selectOptionContaining(page, 'open-register', registerName);
  await page.getByRole('button', { name: t('stepper.next') }).click();
  await page.locator('#open-amount').fill(amount);
  await page.getByRole('button', { name: t('stepper.next') }).click();
  await page.getByRole('button', { name: t('cash.session.open.submit') }).click();
  await expect(page.getByRole('button', { name: t('cash.session.close.button') })).toBeVisible();
}

/**
 * Makes a cash order for the final consumer on the order screen (customer, type, products, summary) and goes on to the
 * payment screen. Each product is added and its quantity raised to the given number.
 */
export async function makeCashOrder(page: Page, webUrl: string, lines: OrderLine[]): Promise<void> {
  await fillCashOrder(page, webUrl, lines);
  await page.getByRole('button', { name: t('sales.order.save') }).click();
  await expect(page).toHaveURL(/\/sales\/checkout\/\d+/);
}

/** A product of an order: its quantity and, when the cashier changes it, its unit price. */
export interface OrderLine {
  readonly sku: string;
  readonly quantity: number;
  readonly unitPrice?: string;
}

/** The steps of makeCashOrder up to the summary, without saving. */
export async function fillCashOrder(page: Page, webUrl: string, lines: OrderLine[]): Promise<void> {
  await page.goto(`${webUrl}/sales/pos`);
  await page.getByRole('button', { name: t('sales.order.customer.finalConsumer'), exact: true }).click();
  await expect(page.getByTestId('selected-customer')).toContainText(t('customers.finalConsumer'));
  await page.getByRole('button', { name: t('stepper.next') }).click();
  await page.locator('#order-type-cash').check();
  await page.getByRole('button', { name: t('stepper.next') }).click();
  for (const line of lines) {
    // As a cashier types and presses Enter: the barcode first, then the text search, whose result is picked.
    await page.locator('#order-product-search').fill(line.sku);
    await page.locator('#order-product-search').press('Enter');
    await page.getByRole('button', { name: new RegExp(line.sku) }).first().click();
    for (let quantity = 1; quantity < line.quantity; quantity++) {
      await page.getByRole('row').filter({ hasText: line.sku })
        .getByRole('button', { name: t('sales.pos.lines.increase') }).click();
    }
    if (line.unitPrice !== undefined) {
      await page.getByRole('row').filter({ hasText: line.sku })
        .getByRole('button', { name: t('sales.order.products.changePrice') }).click();
      const dialog = page.getByRole('dialog');
      await dialog.locator('#order-unit-price').fill(line.unitPrice);
      await dialog.getByRole('button', { name: t('common.save') }).click();
      await expect(dialog).toHaveCount(0);
    }
  }
  await page.getByRole('button', { name: t('stepper.next') }).click();
}

/** Adds one payment on the payment screen. */
export async function addPayment(
  page: Page,
  payment: { method: string; amount: string; received?: string; reference?: string; card?: string },
): Promise<void> {
  await selectOptionContaining(page, 'checkout-pay-method', payment.method);
  await page.locator('#checkout-pay-amount').fill(payment.amount);
  if (payment.received) {
    await page.locator('#checkout-pay-received').fill(payment.received);
  }
  if (payment.reference) {
    await page.locator('#checkout-pay-reference').fill(payment.reference);
  }
  if (payment.card) {
    await page.locator('#checkout-pay-card').fill(payment.card);
  }
  await page.getByRole('button', { name: t('sales.checkout.payment.button') }).click();
}

/**
 * Closes the cash session a user left open on a store, counting exactly what the store expects, so a test starts
 * like a new shift. The tests share the stack: a test that stopped halfway, or that did not need to close its
 * session, would otherwise leave the "My cash" screen showing that session instead of the form to open one.
 */
export async function closeLeftoverSession(storeApiUrl: string, username: string, password?: string): Promise<void> {
  const store = await NodeApi.open(storeApiUrl);
  try {
    await store.signIn(username, password);
    let session: { id: number };
    try {
      session = await store.get<{ id: number }>('/api/v1/cash-sessions/current');
    } catch {
      return; // no open session
    }
    const summary = await store.get<{ expectedByMethod: Record<string, number> }>(
      `/api/v1/cash-sessions/${session.id}/summary`,
    );
    const counts = Object.entries(summary.expectedByMethod)
      .map(([paymentMethodCode, amount]) => ({ paymentMethodCode, amount }));
    await store.post(`/api/v1/cash-sessions/${session.id}/close`, { counts, notes: 'Closed before an E2E test' });
  } finally {
    await store.dispose();
  }
}
