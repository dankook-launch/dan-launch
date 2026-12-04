import { test, expect } from '@playwright/test';

// 실제 API: A 포트가 아직 없는 운영 구성의 접근 차단. 정상 조회 시연과 구분한다.
test('실제 API: A 권한 포트 부재 시 팀 정산 데이터 미노출', async ({
  page,
}, info) => {
  await page.goto('/login?next=/manage/projects/1/settlement');
  await page
    .getByLabel('이메일', { exact: true })
    .fill(process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr');
  await page
    .getByLabel('비밀번호', { exact: true })
    .fill(process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!');
  const response = page.waitForResponse((r) =>
    r.url().endsWith('/api/manage/projects/1/settlement'),
  );
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  expect((await response).status()).toBe(503);
  await expect(page.getByRole('alert')).toContainText('잠시 후 다시 시도');
  await expect(page.getByTestId('settlement-net')).toHaveCount(0);
  const retried = page.waitForResponse((r) =>
    r.url().endsWith('/api/manage/projects/1/settlement'),
  );
  await page.getByRole('button', { name: '다시 시도' }).click();
  expect((await retried).status()).toBe(503);
  await expect(page.getByRole('alert')).toContainText('잠시 후 다시 시도');
  await expect(page.getByTestId('settlement-net')).toHaveCount(0);
  await page.screenshot({
    path: info.outputPath('team-settlement-unavailable-live.png'),
    fullPage: true,
  });
});
