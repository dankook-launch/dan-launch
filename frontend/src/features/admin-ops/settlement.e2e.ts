import { test, expect } from '@playwright/test';

test('정합성 재검사와 대표 확인 미연동 상태의 정산 보류', async ({
  page,
}, testInfo) => {
  if (!process.env.D_E2E_PROJECT_ID)
    throw new Error('D_E2E_PROJECT_ID가 필요합니다.');
  const project = process.env.D_E2E_PROJECT_ID!;
  await page.goto('/login?next=/admin/integrity');
  await page
    .getByLabel('이메일', { exact: true })
    .fill(process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr');
  await page
    .getByLabel('비밀번호', { exact: true })
    .fill(process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!');
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  for (let i = 1; i <= 4; i++)
    await expect(page.getByTestId(`integrity-IC-${i}`)).toContainText(
      '정상 (0건)',
    );
  const refresh = page.waitForResponse((r) =>
    r.url().endsWith('/api/admin/integrity'),
  );
  await page.getByRole('button', { name: '다시 검사', exact: true }).click();
  expect((await refresh).status()).toBe(200);
  await page.screenshot({
    path: testInfo.outputPath('integrity-healthy.png'),
    fullPage: true,
  });
  await page.goto(`/admin/operations/projects/${project}`);
  await page.getByRole('button', { name: '정산', exact: true }).click();
  const before = await (
    await page.request.get(`/api/admin/operations/projects/${project}`)
  ).json();
  expect(before.settlement.status).toBe('PENDING');
  const balanceBefore = (
    await (await page.request.get('/api/me/wallet')).json()
  ).balance;
  await page.getByTestId('settlement-retry').click();
  const response = page.waitForResponse((r) =>
    r
      .url()
      .endsWith(
        `/api/admin/settlements/${before.settlement.settlementId}/retry`,
      ),
  );
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  expect((await response).status()).toBe(503);
  await expect(page.getByRole('dialog')).toContainText('잠시 후 다시 시도');
  await page.screenshot({
    path: testInfo.outputPath('settlement-awaiting-team.png'),
    fullPage: true,
  });
  const after = await (
    await page.request.get(`/api/admin/operations/projects/${project}`)
  ).json();
  expect(after.settlement).toEqual(before.settlement);
  expect(after.settlementTransfers).toEqual([]);
  expect(after.jobs).toEqual(before.jobs);
  expect(
    (await (await page.request.get('/api/me/wallet')).json()).balance,
  ).toBe(balanceBefore);
  const integrity = await (
    await page.request.get('/api/admin/integrity')
  ).json();
  expect(integrity).toHaveLength(4);
  expect(integrity.every((c: { ok: boolean }) => c.ok)).toBe(true);
});
