import { test, expect, type APIRequestContext } from '@playwright/test';
import { randomUUID } from 'node:crypto';

// Real A authorization + D query APIs. No fixed project IDs or intercepted APIs.
for (const actor of ['outsider', 'former-member', 'admin'] as const) {
  test(`리워드 관리 접근 거부: ${actor}`, async ({
    browser,
    playwright,
  }, info) => {
    const baseURL = process.env.E2E_BASE_URL ?? 'http://localhost:5173';
    const contexts: APIRequestContext[] = [];
    async function context() {
      const c = await playwright.request.newContext({ baseURL });
      contexts.push(c);
      return c;
    }
    async function post(c: APIRequestContext, path: string, data: unknown) {
      await c.get('/api/auth/me');
      const csrf = (await c.storageState()).cookies.find(
        (x) => x.name === 'XSRF-TOKEN',
      );
      expect(csrf).toBeDefined();
      const response = await c.post(path, {
        data,
        headers: { 'X-XSRF-TOKEN': decodeURIComponent(csrf!.value) },
      });
      expect(response.ok(), await response.text()).toBeTruthy();
      return response;
    }
    async function member() {
      const c = await context();
      const email = `reward-access-${randomUUID()}@test.local`;
      const password = 'password123!';
      await post(c, '/api/auth/signup', {
        email,
        password,
        passwordConfirm: password,
        name: '권한 검증',
        agreePrivacy: true,
        agreeThirdParty: true,
      });
      await post(c, '/api/auth/login', { email, password });
      return { c, email };
    }
    try {
      const owner = await member();
      const { teamId } = await (
        await post(owner.c, '/api/teams', {
          name: `권한 검증팀 ${randomUUID()}`,
        })
      ).json();
      const projectName = `비공개 초안 ${randomUUID()}`;
      const { projectId } = await (
        await post(owner.c, `/api/teams/${teamId}/projects`, {
          name: projectName,
          tagline: '권한 검증',
          category: 'DIGITAL',
          imageUrl: 'https://example.test/image',
            videoUrl: 'https://example.test/video',
          demoUrl: null,
          problemDescription: '실제 권한 연동 검증',
          progressStage: '베타',
          goalAmount: 150000,
          startAt: new Date(Date.now() + 86400000).toISOString(),
          endAt: new Date(Date.now() + 172800000).toISOString(),
          releaseDueDate: '2027-01-15',
          benefitPolicy: 'CUMULATIVE',
        })
      ).json();
      const manage = `/api/manage/projects/${projectId}`;
      const queries = [
        manage,
        `${manage}/rewards/groups`,
        `${manage}/rewards?minAmount=3000`,
        `${manage}/rewards.csv?minAmount=3000`,
      ];
      // Establish that the fixture exists and these URLs work for its real owner.
      for (const url of queries)
        expect((await owner.c.get(url)).status(), url).toBe(200);

      let denied: APIRequestContext;
      if (actor === 'admin') {
        denied = await context();
        await post(denied, '/api/auth/login', {
          email: process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr',
          password: process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!',
        });
      } else {
        const candidate = await member();
        denied = candidate.c;
        if (actor === 'former-member') {
          await post(owner.c, `/api/teams/${teamId}/members`, {
            email: candidate.email,
          });
          for (const url of queries)
            expect((await denied.get(url)).status(), url).toBe(200);
          await post(denied, `/api/teams/${teamId}/leave`, {});
        }
      }
      for (const url of queries) {
        const response = await denied.get(url);
        expect(response.status(), url).toBe(403);
        expect((await response.json()).code).toBe('FORBIDDEN');
        expect(response.headers()['content-disposition']).toBeUndefined();
        expect(await response.text()).not.toContain(projectName);
      }

      const browserContext = await browser.newContext({
        baseURL,
        storageState: await denied.storageState(),
      });
      try {
        const page = await browserContext.newPage();
        const rewardRequests: string[] = [];
        page.on('request', (request) => {
          if (new URL(request.url()).pathname.startsWith(`${manage}/rewards`))
            rewardRequests.push(request.url());
        });
        const response = page.waitForResponse(
          (r) => new URL(r.url()).pathname === manage,
        );
        await page.goto(`/manage/projects/${projectId}/rewards`);
        expect((await response).status()).toBe(403);
        await expect(page.getByRole('alert')).toBeVisible();
        await expect(
          page.getByRole('heading', { name: projectName }),
        ).toHaveCount(0);
        await expect(page.getByRole('table')).toHaveCount(0);
        await expect(page.getByTestId('reward-csv')).toHaveCount(0);
        const retry = page.waitForResponse(
          (r) => new URL(r.url()).pathname === manage,
        );
        await page.getByRole('button', { name: '다시 시도' }).click();
        expect((await retry).status()).toBe(403);
        await expect(page.getByRole('alert')).toBeVisible();
        expect(rewardRequests).toEqual([]);
        await page.screenshot({
          path: info.outputPath('reward-access-denied.png'),
          fullPage: true,
        });
      } finally {
        await browserContext.close();
      }
    } finally {
      await Promise.all(contexts.map((c) => c.dispose()));
    }
  });
}
