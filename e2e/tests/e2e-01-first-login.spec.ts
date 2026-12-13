import { expect, test } from '@playwright/test';

import { admin, nodes } from '../support/env';
import { t } from '../support/i18n';
import { ChangePasswordPage, LoginPage } from '../support/pages';

/**
 * E2E-01 (first login), stage 2 test plan in docs/plan.md: on a new installation the administrator signs in with the
 * initial password, and the system makes them change it before anything else.
 */
test('E2E-01: the administrator must change the initial password before using the system', async ({ page }) => {
  const login = new LoginPage(page);
  const changePassword = new ChangePasswordPage(page);

  await test.step('signs in with the initial password and lands on the forced password change', async () => {
    await login.open(nodes.central.web);
    await login.signIn(admin.username, admin.initialPassword);
    await changePassword.expectForced();
  });

  await test.step('cannot open any other screen, not even by typing its address', async () => {
    await expect(page.locator('a[href="/admin/users"]')).toHaveCount(0);
    await page.goto(`${nodes.central.web}/admin/users`);
    await changePassword.expectForced();
  });

  await test.step('the new password must be repeated correctly', async () => {
    await changePassword.change(admin.initialPassword, admin.password, `${admin.password}-typo`);
    await expect(page.getByText(t('validation.passwordsMismatch'))).toBeVisible();
    await changePassword.expectForced();
  });

  await test.step('changes the password and is sent back to sign in', async () => {
    await changePassword.change(admin.initialPassword, admin.password);
    await expect(page).toHaveURL(/\/login/);
    await expect(page.getByText(t('session.passwordChanged'))).toBeVisible();
  });

  await test.step('the initial password no longer works', async () => {
    await login.signIn(admin.username, admin.initialPassword);
    await login.expectError('error.INVALID_CREDENTIALS');
  });

  await test.step('with the new password the administrator reaches the system and its menus', async () => {
    await login.open(nodes.central.web);
    await login.signIn(admin.username, admin.password);
    await expect(page).not.toHaveURL(/\/(login|change-password)/);
    await expect(page.locator('#user-menu-button')).toBeVisible();
    await expect(page.locator('a[href="/admin/users"]').first()).toBeVisible();
  });
});
