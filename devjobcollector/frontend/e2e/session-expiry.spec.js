import { expect, test } from '@playwright/test';

async function seed(page, state) {
  await page.route('**/api/v1/**', route => route.fulfill({ json:
    route.request().url().includes('/members/me')
      ? { id: state.user, name: `회원${state.user}`, email: 'member@example.com', role: 'USER' } : [],
  }));
  await page.route('**/api/v1/auth/session', route => route.fulfill({ status: state.signedIn ? 204 : 401 }));
}

test('로그인하지 않은 사용자는 회원 페이지에서 로그인으로 이동한다', async ({ page }) => {
  await seed(page, { signedIn: false });
  await page.goto('/resumes');
  await expect(page).toHaveURL(/\/login\?next=%2Fresumes$/);
});

test('탭 복귀 시 만료된 세션을 확인하고 공개 화면에 머문다', async ({ page }) => {
  const state = { signedIn: true, user: 42 };
  await seed(page, state);
  await page.goto('/terms');
  if (page.viewportSize().width <= 768) await page.getByRole('button', { name: '메뉴 열기', exact: true }).click();
  await expect(page.locator('header').getByRole('button', { name: '로그아웃' }).first()).toBeVisible();
  state.signedIn = false;
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(page.locator('header').getByRole('link', { name: '로그인', exact: true }).first()).toBeAttached();
  await expect(page).toHaveURL(/\/terms$/);
});

test('회원 화면에서 다른 탭의 로그아웃을 반영한다', async ({ page }) => {
  const state = { signedIn: true, user: 42 };
  await seed(page, state);
  await page.goto('/resumes');
  await expect(page.getByRole('heading', { name: '이력서 관리', exact: true })).toBeVisible();
  state.signedIn = false;
  await page.evaluate(() => window.dispatchEvent(new StorageEvent('storage', { key: 'member-session-update' })));
  await expect(page).toHaveURL(/\/login\?next=%2Fresumes$/);
});

test('서버가 회원 요청을 거부하면 로그인으로 이동한다', async ({ page }) => {
  await seed(page, { signedIn: true, user: 42 });
  await page.route('**/api/v1/members/me', route => route.fulfill({ status: 401, json: {} }));
  await page.goto('/resumes');
  await expect(page).toHaveURL(/\/login\?next=%2Fresumes$/);
});

test('다른 계정 로그인 알림은 이전 회원 정보를 다시 조회한다', async ({ page }) => {
  const state = { signedIn: true, user: 42 };
  await seed(page, state);
  let requests = 0;
  await page.route('**/api/v1/members/me', route => {
    requests++;
    return route.fulfill({ json: { id: state.user, name: `회원${state.user}`, role: 'USER' } });
  });
  await page.goto('/resumes');
  await expect(page.getByRole('heading', { name: '이력서 관리', exact: true })).toBeVisible();
  state.user = 43;
  await page.evaluate(() => window.dispatchEvent(new StorageEvent('storage', { key: 'member-session-update' })));
  await expect.poll(() => requests).toBeGreaterThanOrEqual(2);
});
