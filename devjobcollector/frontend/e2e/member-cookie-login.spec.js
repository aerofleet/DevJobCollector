import { test, expect } from '@playwright/test';

test('login uses cookies without exposing a token to browser storage', async ({ page }) => {
  let signedIn = false;
  await page.route('**/api/v1/auth/session', route => route.fulfill({ status: signedIn ? 204 : 401 }));
  await page.route('**/api/v1/auth/login', async route => {
    expect(route.request().headers()['x-djc-request']).toBe('1');
    signedIn = true;
    await route.fulfill({ status: 204 });
  });
  await page.route('**/api/v1/members/me', route => route.fulfill({ json: { id: 42, name: 'Test' } }));
  await page.addInitScript(() => localStorage.setItem('accessToken', 'old-secret'));
  await page.goto('/login');
  await page.getByLabel('아이디 또는 이메일').fill('user@example.com');
  await page.getByLabel('비밀번호', { exact: true }).fill('password');
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  await expect(page).toHaveURL(/\/$/);
  expect(await page.evaluate(() => localStorage.getItem('accessToken'))).toBeNull();
});

test('social callback uses a session cookie and never reads a token from the URL', async ({ page }) => {
  await page.route('**/api/v1/auth/session', route => route.fulfill({ status: 204 }));
  await page.route('**/api/v1/members/me', route => route.fulfill({ json: { id: 42, name: 'Test' } }));
  await page.goto('/oauth/callback?success=1');
  await expect(page).toHaveURL(/\/$/);
  expect(await page.evaluate(() => localStorage.getItem('accessToken'))).toBeNull();
});

test('social callback without a valid cookie does not create a session', async ({ page }) => {
  await page.route('**/api/v1/auth/session', route => route.fulfill({ status: 401 }));
  await page.goto('/oauth/callback?success=1');
  await expect(page.getByText('로그인 세션을 확인하지 못했습니다. 다시 로그인해주세요.')).toBeVisible();
  await expect(page).toHaveURL(/\/oauth\/callback\?success=1$/);
  expect(await page.evaluate(() => localStorage.getItem('accessToken'))).toBeNull();
});
