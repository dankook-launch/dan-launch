import { test, expect } from '@playwright/test';

test('A 회원가입 → 팀 생성 → 팀원 추가 → 대표 위임 → 탈퇴 및 재가입 이력', async ({
  page,
}) => {
  const seed = `${Date.now()}-${Math.random().toString(16).slice(2)}`;
  const leader = `leader-${seed}@test.local`,
    member = `member-${seed}@test.local`;
  async function signup(email: string, name: string) {
    await page.goto('/signup');
    await expect(page.getByTestId('signup-submit')).toBeDisabled();
    await page.getByTestId('signup-email').fill(email);
    await page.getByLabel('비밀번호', { exact: true }).fill('password123!');
    await page
      .getByLabel('비밀번호 확인', { exact: true })
      .fill('password123!');
    await page.getByLabel('이름', { exact: true }).fill(name);
    await page
      .getByLabel('개인정보 수집·이용에 동의합니다.', { exact: false })
      .check();
    await page
      .getByLabel('제3자 정보 제공에 동의합니다.', { exact: false })
      .check();
    await page.getByTestId('signup-submit').click();
    await expect(page).toHaveURL(/login\?signup=1/);
    await expect(
      page.getByText('가입이 완료되었습니다. 로그인해 주세요.'),
    ).toBeVisible();
  }
  async function login(email: string) {
    await page.goto('/login?next=/teams');
    await page.getByTestId('login-email').fill(email);
    await page.getByTestId('login-password').fill('password123!');
    await page.getByTestId('login-submit').click();
    await expect(
      page.getByRole('heading', { name: '내 개발팀' }),
    ).toBeVisible();
  }
  async function logout() {
    await page.getByRole('button', { name: '로그아웃' }).click();
    await expect(page).toHaveURL(/\/projects$/);
  }
  await signup(member, '새 대표');
  await signup(leader, '첫 대표');
  await login(leader);
  await page.getByRole('button', { name: '팀 만들기' }).click();
  await page.getByLabel('팀 이름').fill(`A 검증팀 ${seed}`);
  await page
    .getByLabel('팀 소개 (선택)')
    .fill('실제 A·C API를 이용한 브라우저 검증');
  await page.getByRole('button', { name: '만들기', exact: true }).click();
  await expect(
    page.getByRole('heading', { name: `A 검증팀 ${seed}` }),
  ).toBeVisible();
  const teamUrl = page.url();
  await expect(
    page.getByRole('button', { name: '팀 탈퇴', exact: true }),
  ).toBeDisabled();
  await page.getByLabel('가입된 회원의 이메일').fill(member);
  await page.getByRole('button', { name: '팀원 추가' }).click();
  await expect(
    page.getByRole('cell').filter({ hasText: member }),
  ).toBeVisible();
  await page.getByRole('button', { name: '대표 위임' }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(
    page.getByRole('button', { name: '팀 탈퇴', exact: true }),
  ).toBeEnabled();
  await page.getByRole('button', { name: '팀 탈퇴', exact: true }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(
    page.getByText('아직 가입한 팀이 없습니다. 새 팀을 만들어 보세요.'),
  ).toBeVisible();
  await logout();
  await login(member);
  await page.goto(teamUrl);
  await page.getByLabel('가입된 회원의 이메일').fill(leader);
  await page.getByRole('button', { name: '팀원 추가' }).click();
  await expect(
    page.getByRole('cell').filter({ hasText: leader }),
  ).toBeVisible();
  await page.getByText('탈퇴·내보내기 이력 (1)').click();
  await expect(page.locator('details')).toContainText(leader);
  // Chapter 13 step 3: delegate back through the same real team UI.
  await page.getByRole('button', { name: '대표 위임', exact: true }).click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(
    page.getByRole('button', { name: '팀 탈퇴', exact: true }),
  ).toBeEnabled();
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.screenshot({ path: 'test-results/auth-team.png', fullPage: true });
  await logout();
});
