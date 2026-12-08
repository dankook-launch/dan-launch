import { test, expect } from '@playwright/test';

test('관리자 운영 목록·개별 환불·전체 재실행은 실제 잔액과 화면을 갱신한다', async ({
  page,
}, testInfo) => {
  if (!process.env.D_E2E_PROJECT_ID || !process.env.D_E2E_REFUND_ID)
    throw new Error('D_E2E_PROJECT_ID와 D_E2E_REFUND_ID가 필요합니다.');
  const project = process.env.D_E2E_PROJECT_ID!;
  const refund = process.env.D_E2E_REFUND_ID!;
  await page.goto('/login?next=/admin/operations');
  await page
    .getByLabel('이메일', { exact: true })
    .fill(process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr');
  await page
    .getByLabel('비밀번호', { exact: true })
    .fill(process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!');
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  const row = page.getByTestId(`operation-${project}`);
  await expect(row).toBeVisible();
  await expect(row).toContainText('대기 1');
  await expect(row).toContainText('실패 1');
  const balanceBefore = (
    await (await page.request.get('/api/me/wallet')).json()
  ).balance;
  await page.screenshot({
    path: testInfo.outputPath('operations-list.png'),
    fullPage: true,
  });
  await row.getByRole('link').click();
  const target = page.getByTestId(`refund-row-${refund}`);
  await expect(target).toContainText('실패');
  await page.getByTestId(`refund-retry-${refund}`).click();
  await expect(page.getByRole('dialog')).toBeVisible();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(page.getByTestId(`refund-retry-${refund}`)).toBeDisabled();
  await expect(target).toContainText('완료');
  await expect(target).toContainText('2회');
  await page.getByTestId('refund-retry-all').click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(page.getByTestId('refund-retry-all')).toBeDisabled();
  await expect(page.getByRole('dialog')).not.toBeVisible();
  await expect(
    page.getByText('대기·실패 0건 / 전체 2건', { exact: true }),
  ).toBeVisible();
  expect(
    (await (await page.request.get('/api/me/wallet')).json()).balance,
  ).toBe(balanceBefore + 10000);
  await expect(
    page.getByRole('link', {
      name: `${(balanceBefore + 10000).toLocaleString('ko-KR')}원`,
      exact: true,
    }),
  ).toBeVisible();
  await page.screenshot({
    path: testInfo.outputPath('refunds-done.png'),
    fullPage: true,
  });
  await page.getByRole('button', { name: '작업 이력', exact: true }).click();
  await expect(page.getByRole('table')).toContainText('환불');
  await page.screenshot({
    path: testInfo.outputPath('refund-jobs.png'),
    fullPage: true,
  });
  await page.reload();
  await expect(page.getByTestId('refund-retry-all')).toBeDisabled();
  const cookies = await page.context().cookies();
  const token = cookies.find((c) => c.name === 'XSRF-TOKEN')!.value;
  const duplicate = await page.request.post(
    `/api/admin/refunds/${refund}/retry`,
    { headers: { 'X-XSRF-TOKEN': decodeURIComponent(token) } },
  );
  expect(duplicate.status()).toBe(409);
  expect((await duplicate.json()).code).toBe('NOT_RETRYABLE');
});
