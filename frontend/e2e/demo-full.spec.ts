import { test, expect, type Page, type BrowserContext } from '@playwright/test';
import { randomUUID } from 'node:crypto';

/** Run alone against a fresh demo-profile database; never resets or fabricates business state. */
test('공통 13장: 실제 서비스와 브라우저로 1~17단계 연속 시연', async ({
  page,
  browser,
}) => {
  test.setTimeout(420_000);
  const baseURL = process.env.E2E_BASE_URL ?? 'http://localhost:8080';
  const contexts: BrowserContext[] = [];
  async function login(p: Page, email: string, password = 'demo1234!') {
    await p.goto('/login');
    await p.getByTestId('login-email').fill(email);
    await p.getByTestId('login-password').fill(password);
    await p.getByTestId('login-submit').click();
    await expect(p.getByRole('button', { name: '로그아웃' })).toBeVisible();
  }
  async function user(email: string, password = 'demo1234!') {
    const c = await browser.newContext({ baseURL });
    contexts.push(c);
    const p = await c.newPage();
    await login(p, email, password);
    return p;
  }
  async function read(p: Page, path: string) {
    const r = await p.request.get(path);
    expect(r.ok(), await r.text()).toBeTruthy();
    return r.json();
  }
  async function post(p: Page, path: string, data: unknown, key?: string) {
    await p.request.get('/api/auth/me');
    const cookie = (await p.context().cookies()).find(
      (c) => c.name === 'XSRF-TOKEN',
    )!;
    return p.request.post(path, {
      data,
      headers: {
        'X-XSRF-TOKEN': decodeURIComponent(cookie.value),
        ...(key ? { 'Idempotency-Key': key } : {}),
      },
    });
  }
  async function confirm(p: Page) {
    await p
      .getByRole('dialog')
      .getByRole('button', { name: '확인', exact: true })
      .click();
  }
  async function balance(p: Page): Promise<number> {
    return (await read(p, '/api/me/wallet')).balance;
  }
  async function decision(admin: Page, id: number, value: string) {
    await admin.goto(`/admin/reviews/${id}`);
    await admin.getByTestId(`review-decision-${value}`).check();
    await admin
      .getByLabel('심사 사유', { exact: true })
      .fill('17단계 시연 심사');
    await admin.getByTestId('review-decision-submit').click();
    await confirm(admin);
    await expect(admin).toHaveURL(/\/admin\/reviews$/);
  }
  async function review(p: Page, id: number) {
    await p.goto(`/manage/projects/${id}?tab=reviews`);
    await p.getByTestId('review-request-button').click();
    await confirm(p);
    await expect(p.getByText('심사 중에는 수정할 수 없습니다.')).toBeVisible();
  }
  try {
    const owner = await user('s1@dankook.ac.kr');
    const admin = await user(
      process.env.E2E_ADMIN_EMAIL ?? 'admin@dankook.ac.kr',
      process.env.E2E_ADMIN_PASSWORD ?? 'admin1234!',
    );
    const teams: { teamId: number; name: string }[] = await read(
      owner,
      '/api/teams',
    );
    const seedTeam = teams.find((t) => t.name === 'DEMO 팀 1');
    expect(seedTeam, '빈 전용 DB를 demo 프로필로 시작해야 합니다').toBeTruthy();
    const seeded: { projectId: number; name: string; status: string }[] =
      await read(owner, `/api/teams/${seedTeam!.teamId}/projects`);
    const id = (name: string) => {
      const p = seeded.find((p) => p.name === name);
      expect(p).toBeTruthy();
      return p!.projectId;
    };
    const p1 = id('P1'),
      p3 = id('P3'),
      p4 = id('P4'),
      p5 = id('P5');
    expect(
      seeded.find((p) => p.name === 'P3')!.status,
      '시연 시작 전에 마감됐다면 새 전용 DB로 다시 준비하세요',
    ).toBe('ONGOING');
    const ownerBalance = await balance(owner);
    const email = `demo-new-${randomUUID()}@test.local`;
    let teamId = 0,
      projectId = 0,
      pledgeId = 0;
    let teammate: Page;

    await test.step('01 가입·로그인·0원 지갑', async () => {
      await page.goto('/signup');
      await page.getByTestId('signup-email').fill(email);
      await page.getByLabel('비밀번호', { exact: true }).fill('demo1234!');
      await page.getByLabel('비밀번호 확인', { exact: true }).fill('demo1234!');
      await page.getByLabel('이름', { exact: true }).fill('전체 시연 신규회원');
      await page
        .getByLabel('개인정보 수집·이용에 동의합니다.', { exact: false })
        .check();
      await page
        .getByLabel('제3자 정보 제공에 동의합니다.', { exact: false })
        .check();
      await page.getByTestId('signup-submit').click();
      await expect(page).toHaveURL(/login\?signup=1/);
      await login(page, email);
      expect(await balance(page)).toBe(0);
      await expect(page.getByRole('banner')).toContainText(
        '전체 시연 신규회원',
      );
      await expect(
        page
          .getByRole('banner')
          .getByRole('link', { name: '0원', exact: true }),
      ).toBeVisible();
    });
    await test.step('02 충전 30,000원·같은 키 재전송', async () => {
      await page.goto('/me/wallet');
      await page.getByLabel('충전 금액 (원)', { exact: true }).fill('30000');
      const charged = page.waitForResponse(
        (r) =>
          r.url().endsWith('/api/me/wallet/charges') &&
          r.request().method() === 'POST',
      );
      await page.getByTestId('wallet-charge-button').click();
      const r = await charged;
      expect(r.status()).toBe(201);
      const replay = await post(
        page,
        '/api/me/wallet/charges',
        { amount: 30000 },
        r.request().headers()['idempotency-key'],
      );
      expect(replay.status()).toBe(200);
      expect((await replay.json()).replay).toBe(true);
      await page.reload();
      await expect(page.getByTestId('wallet-balance')).toHaveText('30,000원');
      await expect(page.getByTestId('transfer-row')).toHaveCount(1);
    });
    await test.step('03 팀 생성·팀원 추가·대표 위임 후 되돌리기', async () => {
      await page.goto('/teams');
      await page.getByTestId('team-create').click();
      await page.getByLabel('팀 이름').fill(`전체 시연 ${Date.now()}`);
      await page.getByRole('button', { name: '만들기', exact: true }).click();
      await expect(page).toHaveURL(/\/teams\/\d+$/);
      teamId = Number(page.url().split('/').pop());
      await page.getByLabel('가입된 회원의 이메일').fill('s2@dankook.ac.kr');
      await page.getByRole('button', { name: '팀원 추가' }).click();
      await page
        .getByRole('button', { name: '대표 위임', exact: true })
        .click();
      await confirm(page);
      await expect(
        page.getByRole('button', { name: '팀 탈퇴', exact: true }),
      ).toBeEnabled();
      teammate = await user('s2@dankook.ac.kr');
      await teammate.goto(`/teams/${teamId}`);
      await teammate
        .getByRole('button', { name: '대표 위임', exact: true })
        .click();
      await confirm(teammate);
      await expect(
        teammate.getByRole('button', { name: '팀 탈퇴', exact: true }),
      ).toBeEnabled();
      await page.reload();
      await expect(
        page.getByRole('button', { name: '팀 탈퇴', exact: true }),
      ).toBeDisabled();
    });
    await test.step('04 프로젝트 작성·누적형 혜택 3개', async () => {
      await page.goto(`/teams/${teamId}/projects/new`);
      for (const [label, value] of [
        ['프로젝트 이름', '17단계 신규 프로젝트'],
        ['한 줄 소개', '전체 시연'],
        ['대표 이미지 URL', 'https://example.test/demo.png'],
        ['소개 영상 URL', 'https://example.test/video'],
        ['문제와 해결', '실제 서비스 시연'],
        ['현재 진행 단계', '베타'],
      ])
        await page.getByLabel(label, { exact: true }).fill(value);
      const start = new Date(Date.now() - 3600000);
      await page
        .getByLabel('모집 시작', { exact: true })
        .fill(
          new Date(start.getTime() - start.getTimezoneOffset() * 60000)
            .toISOString()
            .slice(0, 16),
        );
      await page.getByTestId('project-save').click();
      await expect(page).toHaveURL(/\/manage\/projects\/\d+\?tab=benefits/);
      projectId = Number(new URL(page.url()).pathname.split('/').pop());
      for (const [i, amount] of [3000, 10000, 20000].entries()) {
        await page.getByTestId('benefit-add-row').click();
        await page
          .getByLabel('최소 금액(원)', { exact: true })
          .nth(i)
          .fill(String(amount));
        await page
          .getByLabel('혜택 이름', { exact: true })
          .nth(i)
          .fill(`혜택 ${amount}`);
        await page
          .getByLabel('혜택 내용', { exact: true })
          .nth(i)
          .fill('감사 메시지');
        if (i === 2) {
          await page.getByLabel('무제한', { exact: true }).nth(i).uncheck();
          await page
            .getByLabel('선착순 인원', { exact: true })
            .nth(i)
            .fill('10');
        }
      }
      await page.getByTestId('benefit-save').click();
      await expect(page.getByTestId('benefit-save')).toBeDisabled();
      expect(
        (await read(page, `/api/manage/projects/${projectId}`)).status,
      ).toBe('DRAFT');
    });
    await test.step('05 심사 요청·등록비 10,000원', async () => {
      await review(page, projectId);
      expect(await balance(page)).toBe(20000);
    });
    await test.step('06 보완·수정·재요청 무차감·승인', async () => {
      await decision(admin, projectId, 'REVISION');
      await page.goto(`/manage/projects/${projectId}`);
      await page.getByLabel('한 줄 소개', { exact: true }).fill('보완 완료');
      const saved = page.waitForResponse(
        (r) =>
          r.url().endsWith(`/api/manage/projects/${projectId}`) &&
          r.request().method() === 'PUT',
      );
      await page.getByTestId('project-save').click();
      expect((await saved).ok()).toBeTruthy();
      await review(page, projectId);
      expect(await balance(page)).toBe(20000);
      const history = await read(
        page,
        `/api/manage/projects/${projectId}/reviews`,
      );
      expect(history).toHaveLength(2);
      await decision(admin, projectId, 'APPROVED');
    });
    await test.step('07 자동 모집 시작', async () => {
      await expect
        .poll(
          async () =>
            (await read(page, `/api/manage/projects/${projectId}`)).status,
          { timeout: 180000 },
        )
        .toBe('ONGOING');
      await page.goto(`/projects/${projectId}`);
      await expect(page.getByTestId('pledge-start-button')).toBeVisible();
    });
    const supporter = await user('s4@dankook.ac.kr');
    const beforePledge = await balance(supporter);
    await test.step('08 탐색·25,000원 후원·혜택 3개·남은 9/10', async () => {
      await supporter.goto('/projects');
      await supporter.getByTestId(`project-card-${p1}`).click();
      await supporter.getByTestId('pledge-amount-input').fill('25000');
      await supporter.getByTestId('pledge-start-button').click();
      await expect(
        supporter.getByText('남은 10/10', { exact: true }),
      ).toBeVisible();
      const created = supporter.waitForResponse(
        (r) =>
          r.url().endsWith(`/api/projects/${p1}/pledges`) &&
          r.request().method() === 'POST',
      );
      await supporter.getByTestId('pledge-confirm-button').click();
      const r = await created;
      expect(r.status()).toBe(201);
      pledgeId = (await r.json()).pledgeId;
      await expect(supporter.getByTestId('pledge-result')).toBeVisible();
      for (const n of [3000, 10000, 20000])
        await expect(
          supporter.getByText(`혜택 ${n}`, { exact: true }),
        ).toBeVisible();
      expect(await balance(supporter)).toBe(beforePledge - 25000);
      await supporter.goto(`/projects/${p1}`);
      await supporter.getByTestId('pledge-amount-input').fill('25000');
      await expect(
        supporter.getByText('남은 9/10', { exact: true }),
      ).toBeVisible();
    });
    await test.step('09 후원 취소·전액 반환·자리 복구', async () => {
      await supporter.goto('/me/pledges');
      await supporter.getByTestId(`pledge-cancel-${pledgeId}`).click();
      await confirm(supporter);
      await expect(supporter.getByText('취소 · 전액 반환')).toBeVisible();
      expect(await balance(supporter)).toBe(beforePledge);
      await supporter.goto(`/projects/${p1}`);
      await supporter.getByTestId('pledge-amount-input').fill('25000');
      await expect(
        supporter.getByText('남은 10/10', { exact: true }),
      ).toBeVisible();
    });
    await test.step('10 두 브라우저 마지막 자리 경쟁', async () => {
      const rival = await user('s3@dankook.ac.kr');
      const players = [supporter, rival];
      const balances = await Promise.all(players.map(balance));
      await Promise.all(
        players.map((p) => p.goto(`/projects/${p5}/pledge?amount=25000`)),
      );
      for (const p of players)
        await expect(p.getByText('남은 1/1', { exact: true })).toBeVisible();
      let arrived = 0;
      let release!: () => void;
      const gate = new Promise<void>((r) => {
        release = r;
      });
      for (const p of players)
        await p.route(`**/api/projects/${p5}/pledges`, async (route) => {
          if (++arrived === 2) release();
          await gate;
          await route.continue();
        });
      const responses = players.map((p) =>
        p.waitForResponse(
          (r) =>
            r.url().endsWith(`/api/projects/${p5}/pledges`) &&
            r.request().method() === 'POST',
        ),
      );
      await Promise.all(
        players.map((p) => p.getByTestId('pledge-confirm-button').click()),
      );
      const results = await Promise.all(responses);
      expect(results.map((r) => r.status()).sort()).toEqual([201, 409]);
      for (const [i, r] of results.entries()) {
        if (r.status() === 409) {
          expect((await r.json()).code).toBe('BENEFIT_CHANGED');
          await expect(
            players[i].getByTestId('benefit-changed-alert'),
          ).toContainText('0원');
          expect(await balance(players[i])).toBe(balances[i]);
        } else {
          await expect(players[i].getByTestId('pledge-result')).toBeVisible();
          expect(await balance(players[i])).toBe(balances[i] - 25000);
        }
      }
    });
    await test.step('11 자동 마감·수수료 10,800원·대표 지급 169,200원', async () => {
      await expect
        .poll(
          async () =>
            (await read(owner, `/api/manage/projects/${p3}/settlement`))
              .settlement?.status,
          { timeout: 180000, intervals: [1000] },
        )
        .toBe('PAID');
      const view = await read(owner, `/api/manage/projects/${p3}/settlement`);
      expect(view.settlement).toMatchObject({
        grossAmount: 180000,
        feeAmount: 10800,
        netAmount: 169200,
      });
      expect(await balance(owner)).toBe(ownerBalance + 169200);
      await owner.goto(`/manage/projects/${p3}/settlement`);
      await expect(owner.getByTestId('settlement-net')).toContainText(
        '169,200원',
      );
    });
    await test.step('12 대표 출시 등록', async () => {
      await owner
        .getByLabel('출시·공개 URL (선택)')
        .fill('https://example.test/released');
      await owner.getByTestId('release-button').click();
      await confirm(owner);
      await expect(
        owner.getByText('출시·공개가 완료되었습니다.'),
      ).toBeVisible();
    });
    await test.step('13 일괄 코드 두 번·기존 지급 제외·실패 재발송·CSV', async () => {
      await owner.goto(`/manage/projects/${p3}/rewards`);
      await owner.getByTestId('reward-tab-3000').click();
      for (const run of [0, 1]) {
        if (run) await owner.getByTestId('reward-bulk-new').click();
        await owner
          .getByLabel('배정할 코드 (한 줄에 하나)')
          .fill('DEMO-CODE-1\nDEMO-CODE-2\nDEMO-CODE-3');
        await owner.getByTestId('reward-bulk-submit').click();
        await confirm(owner);
        await expect(owner.getByTestId('reward-bulk-result')).toContainText(
          run
            ? '배정 0건 · 기존 지급 3건 · 남은 코드 3개'
            : '배정 3건 · 기존 지급 0건 · 남은 코드 0개',
        );
      }
      const rows: {
        deliveryStatus: string;
        deliveryId: number;
        pledgeId: number;
        attempts: number;
      }[] = await read(
        owner,
        `/api/manage/projects/${p3}/rewards?minAmount=3000`,
      );
      expect(rows).toHaveLength(3);
      for (const row of rows) expect(row.attempts).toBe(1);
      const failed = rows.find((r) => r.deliveryStatus === 'FAILED')!;
      expect(failed).toBeTruthy();
      await owner.getByTestId(`reward-resend-${failed.deliveryId}`).click();
      await confirm(owner);
      await expect(
        owner.getByTestId(`reward-row-${failed.pledgeId}`),
      ).toContainText('2회');
      const download = owner.waitForEvent('download');
      await owner.getByTestId('reward-csv').click();
      expect((await download).suggestedFilename()).toMatch(/\.csv$/);
    });
    await test.step('14 후원자 본인 코드·지급 상태', async () => {
      const recipient = await user('s8+fail@dankook.ac.kr');
      await recipient.goto('/me/pledges');
      await expect(
        recipient.getByText('DEMO-CODE-3', { exact: true }),
      ).toBeVisible();
    });
    await test.step('15 목표 미달·환불 1건 실패·관리자 재실행·중복 지급 없음', async () => {
      const failedUser = await user('s7+rf@dankook.ac.kr');
      const before = await balance(failedUser);
      await expect
        .poll(
          async () => {
            const r = await admin.request.get(
              `/api/admin/operations/projects/${p4}`,
            );
            if (!r.ok()) return 0;
            return (await r.json()).refunds.filter(
              (r: { status: string }) => r.status === 'FAILED',
            ).length;
          },
          { timeout: 180000, intervals: [1000] },
        )
        .toBe(1);
      const detail = await read(admin, `/api/admin/operations/projects/${p4}`);
      expect(
        detail.refunds.filter((r: { status: string }) => r.status === 'DONE'),
      ).toHaveLength(2);
      const failed = detail.refunds.find(
        (r: { status: string }) => r.status === 'FAILED',
      );
      expect(failed.attemptCount).toBe(1);
      await admin.goto(`/admin/operations/projects/${p4}`);
      await admin.getByTestId(`refund-retry-${failed.refundId}`).click();
      const retried = admin.waitForResponse(
        (response) =>
          response
            .url()
            .endsWith(`/api/admin/refunds/${failed.refundId}/retry`) &&
          response.request().method() === 'POST',
      );
      await confirm(admin);
      expect((await retried).ok()).toBe(true);
      await expect(
        admin.getByTestId(`refund-retry-${failed.refundId}`),
      ).toBeDisabled();
      expect(await balance(failedUser)).toBe(before + 60000);
      const again = await post(
        admin,
        `/api/admin/refunds/${failed.refundId}/retry`,
        {},
      );
      expect(again.status()).toBe(409);
      expect(await balance(failedUser)).toBe(before + 60000);
      const after = await read(admin, `/api/admin/operations/projects/${p4}`);
      expect(
        after.refunds.every((r: { status: string }) => r.status === 'DONE'),
      ).toBe(true);
    });
    await test.step('16 플랫폼 수입·정합성', async () => {
      await admin.goto('/admin/revenue');
      await expect(admin.getByTestId('revenue-consistency')).toContainText(
        '→ 일치',
      );
      await admin.goto('/admin/integrity');
      for (const code of ['IC-1', 'IC-2', 'IC-3', 'IC-4'])
        await expect(admin.getByTestId(`integrity-${code}`)).toContainText(
          '정상 (0건)',
        );
    });
    await test.step('17 일반 팀원의 직접 심사 요청 403·데이터 불변', async () => {
      const before = await read(page, `/api/manage/projects/${projectId}`);
      const history = await read(
        page,
        `/api/manage/projects/${projectId}/reviews`,
      );
      const money = await balance(page);
      const denied = await post(
        teammate!,
        `/api/manage/projects/${projectId}/review-request`,
        {},
      );
      expect(denied.status()).toBe(403);
      expect(await read(page, `/api/manage/projects/${projectId}`)).toEqual(
        before,
      );
      expect(
        await read(page, `/api/manage/projects/${projectId}/reviews`),
      ).toEqual(history);
      expect(await balance(page)).toBe(money);
    });
  } finally {
    await Promise.all(contexts.map((c) => c.close()));
  }
});
