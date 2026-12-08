import { test, expect, type Page } from '@playwright/test';
import { readFile } from 'node:fs/promises';
import type { RewardRow } from './api';

// Intercepted responses test UI contracts, not actual A membership or successful live E2E.
const time = '2026-12-05T03:00:00Z';
function row(id: number, minAmount = 1000): RewardRow {
  return {
    pledgeId: id,
    minAmount,
    name: `후원자${id}`,
    email: `supporter${id}@test.local`,
    amount: 5000,
    pledgedAt: time,
    deliveryId: null,
    method: null,
    deliveryStatus: null,
    codeUrl: null,
    memo: null,
    deliveredAt: null,
    attempts: 0,
  };
}
async function setup(page: Page) {
  const state = {
    enabled: true,
    groupsStatus: 200,
    rowsStatus: 200,
    writeStatus: 200,
    csvStatus: 200,
    groupReads: 0,
    rowReads: 0,
    writes: [] as { path: string; body: Record<string, unknown> | null }[],
    rows: [
      row(101),
      {
        ...row(102),
        deliveryId: 202,
        method: 'EMAIL',
        deliveryStatus: 'FAILED',
        codeUrl: 'FAILED-CODE',
        attempts: 1,
        deliveredAt: time,
      },
      {
        ...row(103),
        deliveryId: 203,
        method: 'EMAIL',
        deliveryStatus: 'SENT',
        codeUrl: 'javascript:alert(1)',
        attempts: 1,
        deliveredAt: time,
      },
      {
        ...row(104),
        deliveryId: 204,
        method: 'DIRECT',
        deliveryStatus: 'DIRECT_DONE',
        memo: '외부 처리',
        deliveredAt: time,
      },
      row(105, 3000),
    ] as RewardRow[],
  };
  await page.route((url) => url.pathname.startsWith('/api/'), async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const path = url.pathname;
    const failure = (status: number) =>
      route.fulfill({
        status,
        json: {
          code: status === 403 ? 'FORBIDDEN' : 'BUSY',
          message:
            status === 403 ? '권한이 없습니다.' : '잠시 후 다시 시도해 주세요.',
        },
      });
    if (path === '/api/manage/projects/12' && request.method() === 'GET')
      return route.fulfill({
        json: {
          projectId: 12, teamId: 1, teamName: '계약 검증팀', myRole: 'MEMBER',
          status: state.enabled ? 'SUCCEEDED' : 'ONGOING',
          form: {
            name: '리워드 계약 검증', tagline: '소개', category: 'DIGITAL',
            imageUrl: 'https://example.test/image', videoUrl: 'https://example.test/video',
            demoUrl: null, problemDescription: '문제', progressStage: '베타',
            goalAmount: 10000, startAt: time, endAt: '2026-12-10T03:00:00Z',
            releaseDueDate: '2027-01-01', benefitPolicy: 'CUMULATIVE',
          },
          editableFields: [], benefitCount: 2, regFeePaid: true, regFeeAmount: 10000,
          canRequestReview: false, confirmedAmount: state.enabled ? 20000 : null,
          judgedAt: state.enabled ? time : null, releasedAt: null, releaseUrl: null,
        },
      });
    if (path === '/api/auth/me')
      return route.fulfill({
        json: {
          memberId: 1,
          name: '테스트 팀원',
          email: 'member@test.local',
          role: 'USER',
          department: null,
        },
      });
    if (path === '/api/me/wallet')
      return route.fulfill({ json: { walletId: 1, balance: 0 } });
    if (path.endsWith('/rewards/groups')) {
      state.groupReads++;
      if (state.groupsStatus !== 200) return failure(state.groupsStatus);
      return route.fulfill({
        json: {
          rewardEnabled: state.enabled,
          groups: [1000, 3000]
            .filter((min) => state.rows.some((r) => r.minAmount === min))
            .map((min) => ({
              minAmount: min,
              name: min === 1000 ? '기본 혜택' : '프리미엄 혜택',
              total: state.rows.filter((r) => r.minAmount === min).length,
              undelivered: state.rows.filter(
                (r) => r.minAmount === min && r.deliveryId === null,
              ).length,
            })),
        },
      });
    }
    if (path.endsWith('/rewards.csv')) {
      if (state.csvStatus !== 200) return failure(state.csvStatus);
      expect(url.searchParams.has('filter')).toBe(false);
      return route.fulfill({
        contentType: 'text/csv; charset=UTF-8',
        body: Buffer.from(
          '\uFEFF이름,이메일,후원금액,후원일,혜택,지급상태,코드/링크\r\n"후원자101",x,5000,x,x,UNDELIVERED,""\r\n',
        ),
      });
    }
    if (path.endsWith('/rewards') && request.method() === 'GET') {
      state.rowReads++;
      if (state.rowsStatus !== 200) return failure(state.rowsStatus);
      const min = Number(url.searchParams.get('minAmount'));
      const filter = url.searchParams.get('filter');
      return route.fulfill({
        json: state.rows.filter(
          (r) =>
            r.minAmount === min &&
            (filter === 'ALL' ||
              (filter === 'UNDELIVERED'
                ? r.deliveryId === null
                : r.deliveryStatus === filter)),
        ),
      });
    }
    const body = request.postData()
      ? (request.postDataJSON() as Record<string, unknown>)
      : null;
    state.writes.push({ path, body });
    if (state.writeStatus !== 200) {
      if (state.writeStatus === 409)
        return route.fulfill({
          status: 409,
          json: {
            code: 'ALREADY_DELIVERED',
            message: '이미 지급된 혜택입니다.',
          },
        });
      return failure(state.writeStatus);
    }
    if (path.endsWith('/bulk-direct')) {
      const ids = body!.pledgeIds as number[];
      let done = 0;
      for (const r of state.rows.filter(
        (r) => ids.includes(r.pledgeId) && r.minAmount === body!.minAmount,
      )) {
        if (r.deliveryId === null) {
          Object.assign(r, {
            deliveryId: r.pledgeId + 1000,
            method: 'DIRECT',
            deliveryStatus: 'DIRECT_DONE',
            deliveredAt: time,
          });
          done++;
        }
      }
      return route.fulfill({ json: { done, skipped: ids.length - done } });
    }
    if (path.endsWith('/rewards') && request.method() === 'POST') {
      const r = state.rows.find(
        (r) => r.pledgeId === body!.pledgeId && r.minAmount === body!.minAmount,
      )!;
      Object.assign(r, {
        deliveryId: r.pledgeId + 1000,
        method: body!.method,
        deliveryStatus: body!.method === 'EMAIL' ? 'FAILED' : 'DIRECT_DONE',
        codeUrl: body!.codeUrl,
        memo: body!.memo,
        attempts: body!.method === 'EMAIL' ? 1 : 0,
        deliveredAt: time,
      });
      return route.fulfill({ status: 201, json: r });
    }
    const id = Number(path.match(/rewards\/(\d+)/)?.[1]);
    const r = state.rows.find((r) => r.deliveryId === id);
    if (r && path.endsWith('/resend')) {
      r.attempts++;
      r.deliveryStatus = 'SENT';
      return route.fulfill({ json: r });
    }
    if (r && request.method() === 'PUT') {
      Object.assign(r, { codeUrl: body!.codeUrl, memo: body!.memo });
      if (body!.resend) {
        r.attempts++;
        r.deliveryStatus = 'SENT';
      }
      return route.fulfill({ json: r });
    }
    throw new Error(`Unexpected API: ${request.method()} ${path}`);
  });
  return state;
}

test('계약: 그룹·상태 필터·선택 초기화·안전한 코드 표시', async ({
  page,
}, info) => {
  const state = await setup(page);
  await page.goto('/manage/projects/12/rewards');
  await expect(page.getByTestId('reward-tab-1000')).toContainText(
    '미지급 1 / 전체 4',
  );
  await expect(page.getByTestId('reward-row-103')).toContainText(
    'javascript:alert(1)',
  );
  await expect(page.locator('a[href^="javascript:"]')).toHaveCount(0);
  await page.getByLabel('후원자101 후원 101 선택').check();
  await expect(page.getByTestId('reward-direct-selected')).toContainText('(1)');
  await page.getByTestId('reward-tab-3000').click();
  await expect(page.getByTestId('reward-row-105')).toBeVisible();
  await expect(page.getByTestId('reward-direct-selected')).toBeDisabled();
  await page.getByTestId('reward-tab-1000').click();
  await page.getByLabel('지급 상태', { exact: true }).selectOption('FAILED');
  await expect(page.getByTestId('reward-row-102')).toBeVisible();
  await expect(page.getByTestId('reward-row-101')).toHaveCount(0);
  await page.getByLabel('지급 상태', { exact: true }).selectOption('ALL');
  await expect(page.getByTestId('reward-row-101')).toBeVisible();
  expect(state.writes).toHaveLength(0);
  await page.screenshot({
    path: info.outputPath('rewards-contract.png'),
    fullPage: true,
  });
});

test('계약: 개별 발송 검증·실패 코드 보존·재발송·수정 무효화', async ({
  page,
}) => {
  const state = await setup(page);
  await page.goto('/manage/projects/12/rewards');
  await page
    .getByTestId('reward-row-101')
    .getByRole('button', { name: '코드 입력·발송' })
    .click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '발송', exact: true })
    .click();
  await expect(page.getByRole('dialog').getByRole('alert')).toContainText(
    '입력해 주세요',
  );
  expect(state.writes).toHaveLength(0);
  await page.getByLabel('코드·링크 (필수)', { exact: true }).fill('NEW-CODE');
  await page.getByLabel('메모', { exact: true }).fill('보관 메모');
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '발송', exact: true })
    .click();
  await expect(page.getByRole('dialog')).not.toBeVisible();
  await expect(page.getByTestId('reward-row-101')).toContainText('NEW-CODE');
  await expect(page.getByTestId('reward-tab-1000')).toContainText('미지급 0');
  expect(state.writes[0].body).toMatchObject({
    pledgeId: 101,
    minAmount: 1000,
    method: 'EMAIL',
    codeUrl: 'NEW-CODE',
    memo: '보관 메모',
  });
  await page.getByTestId('reward-resend-1101').click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(page.getByTestId('reward-row-101')).toContainText('2회');
  await page
    .getByTestId('reward-row-101')
    .getByRole('button', { name: '수정', exact: true })
    .click();
  await page.getByLabel('코드·링크 (필수)', { exact: true }).fill('EDITED');
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '저장', exact: true })
    .click();
  await expect(page.getByTestId('reward-row-101')).toContainText('EDITED');
  await expect(page.getByTestId('reward-row-101')).toContainText('2회');
  expect(state.writes.at(-1)!.body).toMatchObject({
    codeUrl: 'EDITED',
    resend: false,
  });
  await page
    .getByTestId('reward-row-101')
    .getByRole('button', { name: '수정', exact: true })
    .click();
  await page.getByLabel('저장 후 재발송').check();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '저장', exact: true })
    .click();
  await expect(page.getByTestId('reward-row-101')).toContainText('3회');
  expect(state.groupReads).toBeGreaterThan(1);
  expect(state.rowReads).toBeGreaterThan(1);
});

test('계약: 선택 외부 지급 확인·기존 지급 선택 불가·DIRECT 수정', async ({
  page,
}) => {
  const state = await setup(page);
  await page.goto('/manage/projects/12/rewards');
  await expect(page.getByLabel('후원자102 후원 102 선택')).toBeDisabled();
  await page.getByLabel('현재 목록의 미지급 대상 전체 선택').check();
  await page.getByTestId('reward-direct-selected').click();
  await expect(page.getByRole('dialog')).toContainText('1명의 혜택');
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '취소', exact: true })
    .click();
  expect(state.writes).toHaveLength(0);
  await page.getByTestId('reward-direct-selected').click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(page.getByRole('dialog')).not.toBeVisible();
  await expect(
    page.getByTestId('reward-row-101').getByRole('cell').nth(3),
  ).toContainText('외부 지급 완료');
  expect(state.writes[0].body).toEqual({ minAmount: 1000, pledgeIds: [101] });
  await expect(page.getByTestId('reward-direct-selected')).toBeDisabled();
  await page
    .getByTestId('reward-row-104')
    .getByRole('button', { name: '수정', exact: true })
    .click();
  await expect(page.getByLabel('저장 후 재발송')).toHaveCount(0);
  await page.getByLabel('메모', { exact: true }).fill('완료 확인');
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '저장', exact: true })
    .click();
  await expect(page.getByRole('dialog')).not.toBeVisible();
  expect(state.writes.at(-1)!.body).toEqual({
    codeUrl: null,
    memo: '완료 확인',
    resend: false,
  });
});

test('계약: 진행 중 읽기 전용·CSV 다운로드 및 실패·빈 상태', async ({
  page,
}, info) => {
  const state = await setup(page);
  state.enabled = false;
  state.rows = [row(101)];
  await page.goto('/manage/projects/12/rewards');
  await expect(page.getByText(/현재 목록은 읽기 전용/)).toBeVisible();
  await expect(page.getByRole('checkbox')).toHaveCount(0);
  await expect(
    page.getByRole('button', { name: '코드 입력·발송' }),
  ).toHaveCount(0);
  await expect(page.getByTestId('reward-direct-selected')).toHaveCount(0);
  const downloaded = page.waitForEvent('download');
  await page.getByTestId('reward-csv').click();
  const download = await downloaded;
  expect(download.suggestedFilename()).toBe('rewards_12_1000.csv');
  const bytes = await readFile((await download.path())!);
  expect([...bytes.subarray(0, 3)]).toEqual([239, 187, 191]);
  expect(bytes.toString('utf8')).toContain('이름,이메일');
  await page.screenshot({
    path: info.outputPath('rewards-readonly-contract.png'),
    fullPage: true,
  });
  state.csvStatus = 503;
  await page.getByTestId('reward-csv').click();
  await expect(page.getByRole('alert')).toContainText(
    'CSV를 내려받지 못했습니다',
  );
  state.rows = [];
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(page.getByText('리워드 지급 대상이 없습니다')).toBeVisible();
  await expect(
    page.getByRole('link', { name: '펀딩 결과·환불 진행 확인' }),
  ).toBeVisible();
  expect(state.writes).toHaveLength(0);
});

test('계약: 권한 오류·재조회·기존 개인정보 숨김·잘못된 ID', async ({
  page,
}) => {
  const state = await setup(page);
  state.groupsStatus = 503;
  await page.goto('/manage/projects/12/rewards');
  await expect(page.getByRole('alert')).toContainText('잠시 후 다시 시도');
  expect(state.rowReads).toBe(0);
  state.groupsStatus = 200;
  await page.getByRole('button', { name: '다시 시도' }).click();
  await expect(page.getByTestId('reward-row-101')).toBeVisible();
  state.rowsStatus = 403;
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(page.getByRole('alert')).toContainText('권한이 없습니다');
  await expect(page.getByText('supporter101@test.local')).toHaveCount(0);
  await expect(page.getByTestId('reward-csv')).toHaveCount(0);
  state.groupsStatus = 403;
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(page.getByTestId('reward-tab-1000')).toHaveCount(0);
  const reads = state.groupReads;
  await page.goto('/manage/projects/not-a-number/rewards');
  await expect(
    page.getByRole('heading', { name: '페이지를 찾을 수 없습니다' }),
  ).toBeVisible();
  expect(state.groupReads).toBe(reads);
});

test('계약: 변경 오류는 자동 재전송 없이 표시하고 데이터를 재조회', async ({
  page,
}) => {
  const state = await setup(page);
  state.writeStatus = 409;
  await page.goto('/manage/projects/12/rewards');
  await page
    .getByTestId('reward-row-101')
    .getByRole('button', { name: '외부 지급 완료', exact: true })
    .click();
  await page
    .getByRole('dialog')
    .getByRole('button', { name: '확인', exact: true })
    .click();
  await expect(page.getByRole('alert')).toContainText('이미 지급된 혜택');
  expect(state.writes).toHaveLength(1);
  expect(state.groupReads).toBeGreaterThan(1);
  await expect(page.getByTestId('reward-row-101')).toContainText('미지급');
});
