import { test, expect } from '@playwright/test';

test('C02 충전 화면과 같은 키 재전송은 잔액을 한 번만 증가시킨다', async ({ page }) => {
  await page.goto('/login?next=/me/wallet');
  await page.getByLabel('이메일', { exact: true }).fill(process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr');
  await page.getByLabel('비밀번호', { exact: true }).fill(process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!');
  await page.getByRole('button', { name: '로그인', exact: true }).click();
  await expect(page.getByTestId('wallet-balance')).toBeVisible();
  const initial = Number((await page.getByTestId('wallet-balance').innerText()).replace(/\D/g, ''));
  await page.getByLabel('충전 금액 (원)', { exact: true }).fill('30000');
  const responsePromise = page.waitForResponse(r => r.url().endsWith('/api/me/wallet/charges') && r.request().method() === 'POST');
  await page.getByTestId('wallet-charge-button').click();
  const response = await responsePromise;
  expect(response.status()).toBe(201);
  const key = response.request().headers()['idempotency-key'];
  await expect(page.getByTestId('wallet-balance')).toHaveText(`${(initial + 30000).toLocaleString('ko-KR')}원`);
  const cookies = await page.context().cookies();
  const csrf = cookies.find(c => c.name === 'XSRF-TOKEN')!.value;
  const replay = await page.request.post('/api/me/wallet/charges', { data: { amount: 30000 }, headers: { 'Idempotency-Key': key, 'X-XSRF-TOKEN': decodeURIComponent(csrf) } });
  expect(replay.status()).toBe(200);
  expect((await replay.json()).replay).toBe(true);
  await page.reload();
  await expect(page.getByTestId('wallet-balance')).toHaveText(`${(initial + 30000).toLocaleString('ko-KR')}원`);
  await expect(page.getByTestId('transfer-row').first()).toContainText('충전');
  await expect(page.getByTestId('transfer-row').first()).toContainText(`${(initial + 30000).toLocaleString('ko-KR')}원`);
  await page.screenshot({ path: 'test-results/wallet.png', fullPage: true });
});
