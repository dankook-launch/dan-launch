import { test, expect } from '@playwright/test';

// Actual application/API with no production A port: denial only, not successful reward E2E.
test('실제 API: 로그인 후 A 권한 포트 부재 503·개인정보 미노출', async ({
  page,
}, info) => {
  await page.goto('/login?next=/manage/projects/1/rewards');
  await page
    .getByLabel('이메일', { exact: true })
    .fill(process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr');
  await page
    .getByLabel('비밀번호', { exact: true })
    .fill(process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!');
  const response = page.waitForResponse((r) =>
    r.url().endsWith('/api/manage/projects/1/rewards/groups'),
  );
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  expect((await response).status()).toBe(503);
  await expect(page.getByRole('alert')).toContainText('잠시 후 다시 시도');
  await expect(page.getByRole('table')).toHaveCount(0);
  await expect(page.getByTestId('reward-csv')).toHaveCount(0);
  const retried = page.waitForResponse((r) =>
    r.url().endsWith('/api/manage/projects/1/rewards/groups'),
  );
  await page.getByRole('button', { name: '다시 시도' }).click();
  expect((await retried).status()).toBe(503);
  await expect(page.getByRole('alert')).toContainText('잠시 후 다시 시도');
  await page.screenshot({
    path: info.outputPath('rewards-unavailable-live.png'),
    fullPage: true,
  });
});
