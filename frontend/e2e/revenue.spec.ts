import { test, expect } from '@playwright/test';

test('C07 관리자 수입과 정합성 표시 및 기간·유형 필터', async ({ page }) => {
  await page.goto('/login?next=/admin/revenue');
  await page.getByLabel('이메일', { exact: true }).fill(process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr');
  await page.getByLabel('비밀번호', { exact: true }).fill(process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!');
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  await expect(page.getByRole('heading', { name: '플랫폼 수입', exact: true })).toBeVisible();
  await expect(page.getByTestId('revenue-consistency')).toContainText('→ 일치');
  await page.getByRole('button', { name: '지난 달', exact: true }).click();
  await page.getByLabel('수입 유형', { exact: true }).selectOption('FEE');
  await expect(page.getByTestId('revenue-consistency')).toContainText('→ 일치');
  await page.screenshot({ path: 'test-results/revenue.png', fullPage: true });
});
