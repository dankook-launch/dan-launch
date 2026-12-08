import { test, expect } from '@playwright/test';

test('A/B/C/D 실제 화면: 작성·혜택·등록비·보완 재심사·원납부자 환불 및 승인·자동 시작·소식', async ({
  page,
}) => {
  test.setTimeout(120_000);
  const stamp = Date.now();
  const email = `project-${stamp}@test.local`;
  await page.goto('/signup');
  await page.getByTestId('signup-email').fill(email);
  await page.getByLabel('비밀번호', { exact: true }).fill('password123!');
  await page.getByLabel('비밀번호 확인', { exact: true }).fill('password123!');
  await page.getByLabel('이름', { exact: true }).fill('프로젝트 대표');
  await page
    .getByLabel('개인정보 수집·이용에 동의합니다.', { exact: false })
    .check();
  await page
    .getByLabel('제3자 정보 제공에 동의합니다.', { exact: false })
    .check();
  await page.getByTestId('signup-submit').click();
  await expect(page).toHaveURL(/login\?signup=1/);
  async function login(who: string, password: string) {
    await page.goto('/login');
    await page.getByTestId('login-email').fill(who);
    await page.getByTestId('login-password').fill(password);
    await page.getByTestId('login-submit').click();
    await expect(page.getByRole('button', { name: '로그아웃' })).toBeVisible();
  }
  async function logout() {
    await page.getByRole('button', { name: '로그아웃' }).click();
    await expect(
      page.getByRole('link', { name: '로그인', exact: true }),
    ).toBeVisible();
  }
  async function decide(id: string, decision: string, reason: string) {
    await logout();
    await login(
      process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr',
      process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!',
    );
    await page.goto(`/admin/reviews/${id}`);
    await page.getByTestId(`review-decision-${decision}`).check();
    await page.getByLabel('심사 사유', { exact: true }).fill(reason);
    await page.getByTestId('review-decision-submit').click();
    await page
      .getByRole('dialog')
      .getByRole('button', { name: '확인', exact: true })
      .click();
    await expect(page).toHaveURL(/\/admin\/reviews$/);
    await logout();
    await login(email, 'password123!');
  }
  await login(email, 'password123!');
  await page.goto('/me/wallet');
  await page.getByLabel('충전 금액 (원)', { exact: true }).fill('30000');
  await page.getByTestId('wallet-charge-button').click();
  await expect(page.getByTestId('wallet-balance')).toHaveText('30,000원');
  await page.goto('/teams');
  await page.getByTestId('team-create').click();
  await page.getByLabel('팀 이름').fill(`심사 검증팀 ${stamp}`);
  await page.getByRole('button', { name: '만들기', exact: true }).click();
  await expect(
    page.getByRole('heading', { name: `심사 검증팀 ${stamp}` }),
  ).toBeVisible();
  const team = page.url().split('/').pop()!;
  async function createProject(name: string) {
    await page.goto(`/teams/${team}/projects/new`);
    await page.getByLabel('프로젝트 이름', { exact: true }).fill(name);
    await page
      .getByLabel('한 줄 소개', { exact: true })
      .fill('실제 서비스 통합 검증');
    await page
      .getByLabel('대표 이미지 URL', { exact: true })
      .fill('https://example.test/project.png');
    await page
      .getByLabel('소개 영상 URL', { exact: true })
      .fill('https://example.test/video');
    await page
      .getByLabel('문제와 해결', { exact: true })
      .fill('학생 프로젝트 공개와 후원');
    await page.getByLabel('현재 진행 단계', { exact: true }).fill('베타');
    const local = new Date(Date.now() - 3600000);
    const dateValue = new Date(
      local.getTime() - local.getTimezoneOffset() * 60000,
    )
      .toISOString()
      .slice(0, 16);
    await page.getByLabel('모집 시작', { exact: true }).fill(dateValue);
    await page.getByTestId('project-save').click();
    await expect(page).toHaveURL(/\/manage\/projects\/\d+\?tab=benefits/);
    const id = new URL(page.url()).pathname.split('/').pop()!;
    for (const [index, amount] of [3000, 10000, 20000].entries()) {
      await page.getByTestId('benefit-add-row').click();
      await page
        .getByLabel('최소 금액(원)', { exact: true })
        .nth(index)
        .fill(String(amount));
      await page
        .getByLabel('혜택 이름', { exact: true })
        .nth(index)
        .fill(`혜택 ${amount}`);
      await page
        .getByLabel('혜택 내용', { exact: true })
        .nth(index)
        .fill('감사 메시지');
      if (amount === 20000) {
        await page.getByLabel('무제한', { exact: true }).nth(index).uncheck();
        await page
          .getByLabel('선착순 인원', { exact: true })
          .nth(index)
          .fill('10');
      }
    }
    await page.getByTestId('benefit-save').click();
    await expect(page.getByTestId('benefit-save')).toBeDisabled();
    return id;
  }
  async function request(id: string, first: boolean) {
    await page.goto(`/manage/projects/${id}?tab=reviews`);
    await page.getByTestId('review-request-button').click();
    await expect(page.getByRole('dialog')).toContainText(
      first
        ? '등록비 10,000원이 차감됩니다.'
        : '보완 후 재요청은 추가 차감이 없습니다.',
    );
    await page
      .getByRole('dialog')
      .getByRole('button', { name: '확인', exact: true })
      .click();
    await expect(
      page.getByText('심사 중에는 수정할 수 없습니다.'),
    ).toBeVisible();
  }
  const rejected = await createProject(`반려 검증 ${stamp}`);
  await request(rejected, true);
  await decide(rejected, 'REVISION', '설명을 보완해 주세요');
  await request(rejected, false);
  await page.goto('/me/wallet');
  await expect(page.getByTestId('wallet-balance')).toHaveText('20,000원');
  await decide(rejected, 'REJECTED', '요건을 충족하지 못했습니다');
  await page.goto('/me/wallet');
  await expect(page.getByTestId('wallet-balance')).toHaveText('30,000원');
  const approved = await createProject(`승인 검증 ${stamp}`);
  await request(approved, true);
  await decide(approved, 'APPROVED', '승인합니다');
  await page.goto(`/manage/projects/${approved}`);
  await expect(
    page.getByText('모집 중에는 소개 내용만 수정할 수 있습니다.'),
  ).toBeVisible({ timeout: 15_000 });
  await expect(
    page.getByLabel('목표 금액 (원)', { exact: true }),
  ).toBeDisabled();
  await expect(page.getByLabel('한 줄 소개', { exact: true })).toBeEnabled();
  await page.getByRole('button', { name: '소식', exact: true }).click();
  await page.getByLabel('소식 제목').fill('공개 모집을 시작합니다');
  await page.getByLabel('소식 본문').fill('많은 관심 부탁드립니다.');
  await page.getByRole('button', { name: '소식 등록' }).click();
  await expect(
    page.getByRole('heading', { name: '공개 모집을 시작합니다' }),
  ).toBeVisible();
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.screenshot({
    path: 'test-results/project-review.png',
    fullPage: true,
  });
  await logout();
  const notice = await page.request.get(`/api/projects/${approved}/notices`);
  expect(notice.status()).toBe(200);
  expect((await notice.json())[0].title).toBe('공개 모집을 시작합니다');
});
