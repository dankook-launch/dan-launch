import {
  test,
  expect,
  type APIRequestContext,
  type Page,
  type BrowserContext,
} from '@playwright/test';
import { randomUUID } from 'node:crypto';

test('13장 8~10: 실제 A 프로젝트에서 탐색·후원·취소·마지막 자리 경쟁', async ({
  browser,
  playwright,
}) => {
  test.setTimeout(120_000);
  const baseURL = process.env.E2E_BASE_URL ?? 'http://localhost:5173';
  const clients: APIRequestContext[] = [];
  const browserContexts: BrowserContext[] = [];
  async function client() {
    const c = await playwright.request.newContext({ baseURL });
    clients.push(c);
    return c;
  }
  async function write(
    c: APIRequestContext,
    path: string,
    data: unknown,
    method: 'post' | 'put' = 'post',
    key?: string,
  ) {
    await c.get('/api/auth/me');
    const csrf = (await c.storageState()).cookies.find(
      (x) => x.name === 'XSRF-TOKEN',
    )!.value;
    const r = await c[method](path, {
      data,
      headers: {
        'X-XSRF-TOKEN': decodeURIComponent(csrf),
        ...(key ? { 'Idempotency-Key': key } : {}),
      },
    });
    expect(r.ok(), await r.text()).toBeTruthy();
    return r;
  }
  async function member(amount: number) {
    const c = await client(),
      email = `pledge-e2e-${randomUUID()}@test.local`;
    await write(c, '/api/auth/signup', {
      email,
      name: '시연 회원',
      password: 'password123!',
      passwordConfirm: 'password123!',
      agreePrivacy: true,
      agreeThirdParty: true,
    });
    await write(c, '/api/auth/login', { email, password: 'password123!' });
    await write(c, '/api/me/wallet/charges', { amount }, 'post', randomUUID());
    return c;
  }
  async function pageFor(c: APIRequestContext) {
    const context = await browser.newContext({
      baseURL,
      storageState: await c.storageState(),
    });
    browserContexts.push(context);
    return context.newPage();
  }
  async function balance(c: APIRequestContext) {
    const r = await c.get('/api/me/wallet');
    expect(r.ok()).toBeTruthy();
    return (await r.json()).balance;
  }
  async function confirm(page: Page) {
    await page.getByTestId('pledge-confirm-button').click();
  }
  try {
    const owner = await member(30000),
      first = await member(30000),
      second = await member(30000),
      admin = await client();
    await write(admin, '/api/auth/login', {
      email: process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr',
      password: process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!',
    });
    const { teamId } = await (
      await write(owner, '/api/teams', { name: `후원 검증 ${randomUUID()}` })
    ).json();
    async function project(capacity: number) {
      const { projectId } = await (
        await write(owner, `/api/teams/${teamId}/projects`, {
          name: `실제 후원 검증 ${capacity}`,
          tagline: 'A/B/C/D 실제 연동',
          category: 'DIGITAL',
          imageUrl: 'https://example.test/image',
          videoUrl: 'https://example.test/video',
          demoUrl: null,
          problemDescription: '실제 API 시연',
          progressStage: '베타',
          goalAmount: 150000,
          startAt: new Date(Date.now() - 86400000).toISOString(),
          endAt: new Date(Date.now() + 600000).toISOString(),
          releaseDueDate: '2027-01-15',
          benefitPolicy: 'CUMULATIVE',
        })
      ).json();
      await write(
        owner,
        `/api/manage/projects/${projectId}/benefits`,
        {
          benefits: [3000, 10000, 20000].map((minAmount) => ({
            minAmount,
            name: `혜택 ${minAmount}`,
            description: '누적형',
            capacity: minAmount === 20000 ? capacity : null,
          })),
        },
        'put',
      );
      await write(
        owner,
        `/api/manage/projects/${projectId}/review-request`,
        {},
      );
      await write(admin, `/api/admin/reviews/${projectId}/decision`, {
        decision: 'APPROVED',
      });
      await expect
        .poll(
          async () =>
            (
              await (
                await owner.get(`/api/manage/projects/${projectId}`)
              ).json()
            ).status,
          { timeout: 90000 },
        )
        .toBe('ONGOING');
      return projectId;
    }
    const projectId = await project(10),
      page = await pageFor(first);
    // Find the actual card through pagination: do not rely on the accumulated E2E DB order.
    const list = await (await first.get('/api/projects?page=0&size=12')).json();
    let found = false;
    for (let n = 0; n < list.totalPages; n++) {
      await page.goto(`/projects?page=${n}`);
      const card = page.getByTestId(`project-card-${projectId}`);
      await expect(page.getByText('마감이 가까운 순')).toBeVisible();
      await expect(
        page.locator('[data-testid^="project-card-"]').first(),
      ).toBeVisible();
      if (await card.count()) {
        await card.click();
        found = true;
        break;
      }
    }
    expect(found).toBeTruthy();
    await page.getByTestId('pledge-amount-input').fill('25000');
    await page.getByTestId('pledge-start-button').click();
    await expect(page.getByText('남은 10/10', { exact: true })).toBeVisible();
    const created = page.waitForResponse(
      (r) =>
        r.url().endsWith(`/api/projects/${projectId}/pledges`) &&
        r.request().method() === 'POST',
    );
    await confirm(page);
    const response = await created;
    expect(response.status()).toBe(201);
    const { pledgeId } = await response.json();
    await expect(page.getByTestId('pledge-result')).toBeVisible();
    for (const amount of [3000, 10000, 20000])
      await expect(
        page.getByText(`혜택 ${amount}`, { exact: true }),
      ).toBeVisible();
    expect(await balance(first)).toBe(5000);
    await page.goto(`/projects/${projectId}`);
    await page.getByTestId('pledge-amount-input').fill('25000');
    await expect(
      page.getByText('남은 9/10', { exact: true }).first(),
    ).toBeVisible();
    await page.goto('/me/pledges');
    await page.getByTestId(`pledge-cancel-${pledgeId}`).click();
    await page
      .getByRole('dialog')
      .getByRole('button', { name: '확인', exact: true })
      .click();
    await expect(page.getByText('취소 · 전액 반환')).toBeVisible();
    expect(await balance(first)).toBe(30000);
    await page.goto(`/projects/${projectId}`);
    await page.getByTestId('pledge-amount-input').fill('25000');
    await expect(
      page.getByText('남은 10/10', { exact: true }).first(),
    ).toBeVisible();

    const raceId = await project(1),
      other = await pageFor(second);
    await Promise.all([
      page.goto(`/projects/${raceId}/pledge?amount=25000`),
      other.goto(`/projects/${raceId}/pledge?amount=25000`),
    ]);
    for (const p of [page, other])
      await expect(p.getByText('남은 1/1', { exact: true })).toBeVisible();
    // Barrier holds both real POSTs until both browser UIs submit their stale preview.
    let arrived = 0;
    let release!: () => void;
    const gate = new Promise<void>((resolve) => {
      release = resolve;
    });
    for (const p of [page, other])
      await p.route(`**/api/projects/${raceId}/pledges`, async (route) => {
        arrived++;
        if (arrived === 2) release();
        await gate;
        await route.continue();
      });
    const responses = [page, other].map((p) =>
      p.waitForResponse(
        (r) =>
          r.url().endsWith(`/api/projects/${raceId}/pledges`) &&
          r.request().method() === 'POST',
      ),
    );
    await Promise.all([confirm(page), confirm(other)]);
    const result = await Promise.all(responses);
    expect(result.map((r) => r.status()).sort()).toEqual([201, 409]);
    const losingIndex = result.findIndex((r) => r.status() === 409);
    expect((await result[losingIndex].json()).code).toBe('BENEFIT_CHANGED');
    await expect(
      [page, other][losingIndex].getByTestId('benefit-changed-alert'),
    ).toContainText('0원');
    await expect(
      [page, other][1 - losingIndex].getByTestId('pledge-result'),
    ).toBeVisible();
    expect(await balance([first, second][losingIndex])).toBe(30000);
    expect(await balance([first, second][1 - losingIndex])).toBe(5000);
    const adminPage = await pageFor(admin);
    await adminPage.goto('/admin/integrity');
    for (const code of ['IC-1', 'IC-2', 'IC-3', 'IC-4'])
      await expect(adminPage.getByTestId(`integrity-${code}`)).toContainText(
        '정상 (0건)',
      );
  } finally {
    await Promise.all(browserContexts.map((c) => c.close()));
    await Promise.all(clients.map((c) => c.dispose()));
  }
});
