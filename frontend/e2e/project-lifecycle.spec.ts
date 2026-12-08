import { test, expect, type APIRequestContext } from '@playwright/test';
import { randomUUID } from 'node:crypto';

test('실제 A/B/C/D: 대표 변경 후 정산·출시·리워드 표시·권한 거부·정합성', async ({
  page,
  playwright,
}) => {
  test.setTimeout(120_000);
  const baseURL = process.env.E2E_BASE_URL ?? 'http://localhost:5173';
  const contexts: APIRequestContext[] = [];
  async function context() {
    const c = await playwright.request.newContext({ baseURL });
    contexts.push(c);
    return c;
  }
  async function mutate(
    c: APIRequestContext,
    method: 'post' | 'put',
    path: string,
    data: unknown,
    key?: string,
  ) {
    await c.get('/api/auth/me');
    const csrf = (await c.storageState()).cookies.find(
      (x) => x.name === 'XSRF-TOKEN',
    )!.value;
    return c[method](path, {
      data,
      headers: {
        'X-XSRF-TOKEN': decodeURIComponent(csrf),
        ...(key ? { 'Idempotency-Key': key } : {}),
      },
    });
  }
  async function post(
    c: APIRequestContext,
    path: string,
    data: unknown,
    key?: string,
  ) {
    const response = await mutate(c, 'post', path, data, key);
    expect(response.ok(), await response.text()).toBeTruthy();
    return response;
  }
  async function member(name: string, amount: number, failMail = false) {
    const c = await context(),
      email = `lifecycle-${randomUUID()}${failMail ? '+fail' : ''}@test.local`;
    const { memberId } = await (
      await post(c, '/api/auth/signup', {
        email,
        password: 'password123!',
        passwordConfirm: 'password123!',
        name,
        agreePrivacy: true,
        agreeThirdParty: true,
      })
    ).json();
    await post(c, '/api/auth/login', { email, password: 'password123!' });
    if (amount)
      await post(c, '/api/me/wallet/charges', { amount }, randomUUID());
    return { c, email, memberId };
  }
  async function browserLogin(email: string, password = 'password123!') {
    await page.goto('/login');
    await page.getByTestId('login-email').fill(email);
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
  try {
    const owner = await member('원대표', 30000),
      next = await member('현재대표', 0),
      supporter = await member('후원자', 180000),
      failedMailSupporter = await member('모의 발송 실패 후원자', 60000, true);
    const admin = await context();
    await post(admin, '/api/auth/login', {
      email: process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr',
      password: process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!',
    });
    const { teamId } = await (
      await post(owner.c, '/api/teams', { name: '전체 연동 검증팀' })
    ).json();
    await post(owner.c, `/api/teams/${teamId}/members`, { email: next.email });
    const { projectId } = await (
      await post(owner.c, `/api/teams/${teamId}/projects`, {
        name: '실제 정산·출시 검증',
        tagline: 'A/B/C/D 전체 연동',
        category: 'DIGITAL',
        imageUrl: 'https://example.test/image',
        videoUrl: 'https://example.test/video',
        demoUrl: null,
        problemDescription: '공개 모집',
        progressStage: '베타',
        goalAmount: 150000,
        startAt: new Date(Date.now() - 86400000).toISOString(),
        endAt: new Date(Date.now() + 40000).toISOString(),
        releaseDueDate: '2027-01-15',
        benefitPolicy: 'CUMULATIVE',
      })
    ).json();
    const benefits = await mutate(
      owner.c,
      'put',
      `/api/manage/projects/${projectId}/benefits`,
      {
        benefits: [3000, 10000, 20000].map((minAmount) => ({
          minAmount,
          name: `혜택 ${minAmount}`,
          description: '테스트 혜택',
          capacity: minAmount === 20000 ? 10 : null,
        })),
      },
    );
    expect(benefits.ok()).toBeTruthy();
    // Chapter 13 step 17: the teammate must be denied without review/payment mutations.
    const denied = await mutate(
      next.c,
      'post',
      `/api/manage/projects/${projectId}/review-request`,
      {},
    );
    expect(denied.status()).toBe(403);
    const unchanged = await (
      await owner.c.get(`/api/manage/projects/${projectId}`)
    ).json();
    expect(unchanged.status).toBe('DRAFT');
    expect(unchanged.regFeePaid).toBe(false);
    expect(
      await (
        await owner.c.get(`/api/manage/projects/${projectId}/reviews`)
      ).json(),
    ).toEqual([]);
    await post(owner.c, `/api/manage/projects/${projectId}/review-request`, {});
    await post(admin, `/api/admin/reviews/${projectId}/decision`, {
      decision: 'APPROVED',
    });
    await expect
      .poll(
        async () =>
          (
            await (
              await owner.c.get(`/api/manage/projects/${projectId}`)
            ).json()
          ).status,
      )
      .toBe('ONGOING');
    const ids: number[] = [];
    for (let i = 0; i < 3; i++)
      ids.push(
        (
          await (
            await post(
              i === 2 ? failedMailSupporter.c : supporter.c,
              `/api/projects/${projectId}/pledges`,
              { amount: 60000, expectedMinAmounts: [3000, 10000, 20000] },
              randomUUID(),
            )
          ).json()
        ).pledgeId,
      );
    await post(owner.c, `/api/teams/${teamId}/leader`, {
      memberId: next.memberId,
    });
    await browserLogin(next.email);
    await page.goto(`/manage/projects/${projectId}/settlement`);
    await expect
      .poll(
        async () =>
          (
            await (
              await next.c.get(`/api/manage/projects/${projectId}/settlement`)
            ).json()
          ).settlement?.status,
        { timeout: 60000, intervals: [1000] },
      )
      .toBe('PAID');
    await page.getByRole('button', { name: '새로고침', exact: true }).click();
    await expect(page.getByTestId('settlement-net')).toContainText('169,200원');
    await page
      .getByLabel('출시·공개 URL (선택)')
      .fill('https://example.test/released');
    await page.getByTestId('release-button').click();
    await page
      .getByRole('dialog')
      .getByRole('button', { name: '확인', exact: true })
      .click();
    await expect(page.getByText('출시·공개가 등록되었습니다.')).toBeVisible();
    await expect(page.getByText('출시·공개가 완료되었습니다.')).toBeVisible();
    await page.evaluate(() => window.scrollTo(0, 0));
    await page.screenshot({
      path: 'test-results/project-release.png',
      fullPage: true,
    });
    // D UI is merged. Exercise Q3 and the individual delivery paths on every run.
    {
      await page.goto(`/manage/projects/${projectId}/rewards`);
      await expect(
        page.getByRole('heading', { name: '실제 정산·출시 검증', exact: true }),
      ).toBeVisible();
      await page.getByTestId('reward-tab-3000').click();
      const bulkPath = `/api/manage/projects/${projectId}/rewards/bulk`;
      const requests: { key: string | undefined; body: string | null }[] = [];
      page.on('request', (request) => {
        if (
          new URL(request.url()).pathname === bulkPath &&
          request.method() === 'POST'
        )
          requests.push({
            key: request.headers()['idempotency-key'],
            body: request.postData(),
          });
      });
      // Server commits, response is lost. Do not mock the business response or DB.
      await page.route(
        `**${bulkPath}`,
        async (route) => {
          const response = await route.fetch();
          expect(response.ok()).toBeTruthy();
          await route.abort('failed');
        },
        { times: 1 },
      );
      await page
        .getByLabel('배정할 코드 (한 줄에 하나)')
        .fill('Q3-FIRST\nQ3-SECOND\nQ3-FAIL');
      await page.getByTestId('reward-bulk-submit').click();
      await page
        .getByRole('dialog')
        .getByRole('button', { name: '확인', exact: true })
        .click();
      await expect(page.getByTestId('reward-bulk-retry')).toBeEnabled();
      await page.reload();
      await page.getByTestId('reward-tab-3000').click();
      await page.getByTestId('reward-bulk-retry').click();
      await expect(page.getByTestId('reward-bulk-result')).toContainText(
        '배정 3건 · 기존 지급 0건 · 남은 코드 0개',
      );
      expect(requests).toHaveLength(2);
      expect(requests[0].key).toBeTruthy();
      expect(requests[1]).toEqual(requests[0]);
      await page.getByTestId('reward-bulk-new').click();
      await page
        .getByLabel('배정할 코드 (한 줄에 하나)')
        .fill('Q3-FIRST\nQ3-SECOND\nQ3-FAIL');
      await page.getByTestId('reward-bulk-submit').click();
      await page
        .getByRole('dialog')
        .getByRole('button', { name: '확인', exact: true })
        .click();
      await expect(page.getByTestId('reward-bulk-result')).toContainText(
        '배정 0건 · 기존 지급 3건 · 남은 코드 3개',
      );
      expect(requests[2].key).not.toBe(requests[0].key);
      const bulkRows = await (
        await next.c.get(
          `/api/manage/projects/${projectId}/rewards?minAmount=3000`,
        )
      ).json();
      expect(bulkRows).toHaveLength(3);
      for (const entry of bulkRows) expect(entry.attempts).toBe(1);
      const failed = bulkRows.find(
        (entry: { pledgeId: number }) => entry.pledgeId === ids[2],
      );
      expect(failed.deliveryStatus).toBe('FAILED');
      await page.getByTestId(`reward-resend-${failed.deliveryId}`).click();
      await page
        .getByRole('dialog')
        .getByRole('button', { name: '확인', exact: true })
        .click();
      await expect(page.getByTestId(`reward-row-${ids[2]}`)).toContainText(
        '2회',
      );
      const afterRetry = await (
        await next.c.get(
          `/api/manage/projects/${projectId}/rewards?minAmount=3000`,
        )
      ).json();
      expect(
        afterRetry.find(
          (entry: { pledgeId: number }) => entry.pledgeId === ids[2],
        ).deliveryStatus,
      ).toBe('SENT');
      await page.getByTestId('reward-tab-20000').click();
      const row = page.getByTestId(`reward-row-${ids[1]}`);
      await row.getByRole('button', { name: '코드 입력·발송' }).click();
      await page
        .getByLabel('코드·링크 (필수)', { exact: true })
        .fill('A-D-UI-CODE');
      await page
        .getByRole('dialog')
        .getByRole('button', { name: '발송', exact: true })
        .click();
      await expect(row).toContainText('A-D-UI-CODE');
      await expect(row.getByRole('cell').nth(3)).toContainText('발송');
      await row.getByRole('button', { name: '수정', exact: true }).click();
      await page.getByLabel('저장 후 재발송').check();
      await page
        .getByRole('dialog')
        .getByRole('button', { name: '저장', exact: true })
        .click();
      await expect(row).toContainText('2회');
      const download = page.waitForEvent('download');
      await page.getByTestId('reward-csv').click();
      expect((await download).suggestedFilename()).toMatch(/\.csv$/);
      await page.evaluate(() => window.scrollTo(0, 0));
      await page.screenshot({
        path: 'test-results/rewards-a-real.png',
        fullPage: true,
      });
    }
    const sent = await post(
      owner.c,
      `/api/manage/projects/${projectId}/rewards`,
      {
        pledgeId: ids[0],
        minAmount: 20000,
        method: 'EMAIL',
        codeUrl: 'A-INTEGRATION-CODE',
        memo: '실제 A 팀원',
      },
    );
    expect((await sent.json()).deliveryStatus).toBe('SENT');
    await post(owner.c, `/api/teams/${teamId}/leave`, {});
    const revoked = await mutate(
      owner.c,
      'post',
      `/api/manage/projects/${projectId}/rewards`,
      { pledgeId: ids[1], minAmount: 20000, method: 'DIRECT' },
    );
    expect(revoked.status()).toBe(403);
    await logout();
    await browserLogin(supporter.email);
    await page.goto('/me/pledges');
    await expect(
      page.getByText('A-INTEGRATION-CODE', { exact: true }),
    ).toBeVisible();
    await logout();
    await browserLogin(
      process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr',
      process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!',
    );
    await page.goto('/admin/integrity');
    for (const code of ['IC-1', 'IC-2', 'IC-3', 'IC-4'])
      await expect(page.getByTestId(`integrity-${code}`)).toContainText(
        '정상 (0건)',
      );
  } finally {
    await Promise.all(contexts.map((c) => c.dispose()));
  }
});
