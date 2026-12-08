import { test, expect } from '@playwright/test';
test('실제 A 권한: 외부 관리자는 팀 정산을 조회할 수 없다', async ({
  page,
  playwright,
}) => {
  const baseURL = process.env.D_E2E_BASE_URL!;
  const actor = await playwright.request.newContext({ baseURL });
  async function post(path: string, data: unknown) {
    await actor.get('/api/auth/me');
    const state = await actor.storageState();
    const token = state.cookies.find((c) => c.name === 'XSRF-TOKEN')!.value;
    const response = await actor.post(path, {
      data,
      headers: { 'X-XSRF-TOKEN': decodeURIComponent(token) },
    });
    expect(response.ok()).toBeTruthy();
    return response;
  }
  try {
    const email = `settlement-outsider-${Date.now()}@test.local`;
    await post('/api/auth/signup', {
      email,
      password: 'password123!',
      passwordConfirm: 'password123!',
      name: '정산 팀 대표',
      agreePrivacy: true,
      agreeThirdParty: true,
    });
    await post('/api/auth/login', { email, password: 'password123!' });
    const { teamId } = await (
      await post('/api/teams', { name: '실제 A 권한 검증팀' })
    ).json();
    const { projectId } = await (
      await post(`/api/teams/${teamId}/projects`, {
        name: '권한 검증 프로젝트',
        tagline: '소개',
        category: 'DIGITAL',
        imageUrl: 'https://example.test/image',
        videoUrl: 'https://example.test/video',
        demoUrl: null,
        problemDescription: '설명',
        progressStage: '베타',
        goalAmount: 10000,
        startAt: new Date(Date.now() + 86400000).toISOString(),
        endAt: new Date(Date.now() + 86400000 * 2).toISOString(),
        releaseDueDate: '2027-01-15',
        benefitPolicy: 'CUMULATIVE',
      })
    ).json();
    await page.goto(`/login?next=/manage/projects/${projectId}/settlement`);
    await page
      .getByTestId('login-email')
      .fill(process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr');
    await page
      .getByTestId('login-password')
      .fill(process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!');
    const response = page.waitForResponse((r) =>
      r.url().endsWith(`/api/manage/projects/${projectId}/settlement`),
    );
    await page.getByTestId('login-submit').click();
    expect((await response).status()).toBe(403);
    await expect(page.getByRole('alert')).toContainText('권한이 없습니다.');
    await expect(page.getByTestId('settlement-net')).toHaveCount(0);
    await expect(page.getByTestId('release-button')).toHaveCount(0);
  } finally {
    await actor.dispose();
  }
});
