import { expect, test } from '@playwright/test';

async function mockAuth(page, state) {
  await page.route('http://localhost:8080/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    const headers = { 'Access-Control-Allow-Origin': 'http://127.0.0.1:4174',
      'Access-Control-Allow-Credentials': 'true', 'Access-Control-Allow-Headers': '*',
      'Access-Control-Allow-Methods': 'GET,POST,OPTIONS' };
    if (request.method() === 'OPTIONS') return route.fulfill({ status: 204, headers });
    if (path === '/api/v1/auth/session') return route.fulfill({ status: state.signedIn ? 204 : 401, headers });
    if (path === '/api/v1/auth/account-links/google/start') {
      expect(request.headers()['x-djc-request']).toBe('1');
      expect(request.headers().authorization).toBeUndefined();
      return route.fulfill({ headers, json: { authorizationPath: '/oauth2/authorization/google', expiresInSeconds: 300 } });
    }
    if (path === '/oauth2/authorization/github') {
      state.signedIn = true;
      return route.fulfill({ status: 302, headers: { Location: 'http://127.0.0.1:4174/oauth/callback?success=1' } });
    }
    return route.fulfill({ status: 200, contentType: 'text/html', body: '<p>OAuth authorization</p>' });
  });
}

test('인증된 기존 계정은 Google 연결을 자동 시작한다', async ({ page }) => {
  await mockAuth(page, { signedIn: true });
  const start = page.waitForRequest(request => request.method() === 'POST' && request.url().includes('/account-links/google/start'));
  await page.goto('/oauth/callback?error=ACCOUNT_LINK_REQUIRED&provider=google');
  await start;
  await expect(page).toHaveURL('http://localhost:8080/oauth2/authorization/google?cookie_session=1');
});

test('기존 계정 인증이 없으면 연결 버튼을 노출하지 않는다', async ({ page }) => {
  await mockAuth(page, { signedIn: false });
  await page.goto('/oauth/callback?error=ACCOUNT_LINK_REQUIRED&provider=google');
  await expect(page.getByText('같은 이메일의 기존 가입 방식으로 로그인해주세요. 인증 후 계정 연결을 자동으로 계속합니다.')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Google 계정 연결' })).toHaveCount(0);
});

test('Google 충돌 후 GitHub 재인증을 마치면 Google 연결을 자동 재개한다', async ({ page }) => {
  await mockAuth(page, { signedIn: false });
  await page.goto('/oauth/callback?error=ACCOUNT_LINK_REQUIRED&provider=google');
  const start = page.waitForRequest(request => request.method() === 'POST' && request.url().includes('/account-links/google/start'));
  await page.getByTitle('github').click();
  await start;
  await expect(page).toHaveURL('http://localhost:8080/oauth2/authorization/google?cookie_session=1');
});

test('Google 연결 성공 callback은 연결 상태를 폐기한다', async ({ page }) => {
  await mockAuth(page, { signedIn: true });
  await page.addInitScript(() => {
    sessionStorage.setItem('pendingAccountLinkProvider', JSON.stringify({ provider: 'google', createdAt: Date.now() }));
    sessionStorage.setItem('accountLinkInProgressProvider', 'google');
  });
  await page.goto('/oauth/callback?success=1');
  await expect(page).toHaveURL('/');
  expect(await page.evaluate(() => ({ accessToken: localStorage.getItem('accessToken'),
    pending: sessionStorage.getItem('pendingAccountLinkProvider'), inProgress: sessionStorage.getItem('accountLinkInProgressProvider') })))
    .toEqual({ accessToken: null, pending: null, inProgress: null });
});

test('기존 로그인 중 연결 충돌 시 연결 상태를 폐기한다', async ({ page }) => {
  await mockAuth(page, { signedIn: true });
  await page.addInitScript(() => {
    sessionStorage.setItem('pendingAccountLinkProvider', JSON.stringify({ provider: 'google', createdAt: Date.now() }));
    sessionStorage.setItem('accountLinkInProgressProvider', 'google');
  });
  await page.goto('/oauth/callback?error=ACCOUNT_LINK_CONFLICT&provider=google');
  await expect(page).toHaveURL('/');
  expect(await page.evaluate(() => sessionStorage.getItem('pendingAccountLinkProvider'))).toBeNull();
});
