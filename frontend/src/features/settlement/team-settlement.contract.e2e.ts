import { test, expect, type Page } from '@playwright/test';
import type { SettlementView } from './api';

// 화면 계약 테스트. 실제 A/B/C/D 연동은 e2e 프로젝트 시나리오에서 별도 검증한다.
const now = '2026-12-04T10:00:00Z';
function success(): SettlementView {
  return {
    projectId: 12,
    status: 'SUCCEEDED',
    goalAmount: 150000,
    confirmedAmount: 180000,
    judgedAt: now,
    isLeader: true,
    releasedAt: null,
    releaseUrl: null,
    settlement: {
      settlementId: 7,
      grossAmount: 180000,
      feeRate: 0.06,
      feeAmount: 10800,
      netAmount: 169200,
      status: 'PAID',
      paidAt: now,
      recipientName: '테스트 대표',
      lastError: null,
    },
    refundProgress: null,
    jobs: [{ jobType: 'SETTLE', status: 'DONE', startedAt: now, endedAt: now }],
  };
}
async function mockApi(
  page: Page,
  read: () => { status: number; body: unknown },
  onSettlement = () => {},
) {
  await page.route((url) => url.pathname.startsWith('/api/'), async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === '/api/auth/me')
      return route.fulfill({
        json: {
          memberId: 1,
          email: 'member@test.local',
          name: '테스트 팀원',
          department: null,
          role: 'USER',
        },
      });
    if (path === '/api/me/wallet')
      return route.fulfill({ json: { walletId: 1, balance: 0 } });
    if (path === '/api/manage/projects/12') {
      const result = read();
      if (result.status !== 200)
        return route.fulfill({ status: result.status, json: result.body });
      const d = result.body as SettlementView;
      return route.fulfill({
        json: {
          projectId: 12,
          teamId: 1,
          teamName: '테스트 팀',
          myRole: d.isLeader ? 'LEADER' : 'MEMBER',
          status: d.status,
          form: { name: '테스트 프로젝트' },
          editableFields: [],
          benefitCount: 1,
          regFeePaid: true,
          regFeeAmount: 10000,
          canRequestReview: false,
          confirmedAmount: d.confirmedAmount,
          judgedAt: d.judgedAt,
          releasedAt: d.releasedAt,
          releaseUrl: d.releaseUrl,
        },
      });
    }
    if (path === '/api/manage/projects/12/settlement') {
      onSettlement();
      const result = read();
      return route.fulfill({ status: result.status, json: result.body });
    }
    throw new Error(`예상하지 않은 API 호출: ${path}`);
  });
}

test('계약 화면: 성공 정산 금액·지급일시·이력과 독립 출시 안내', async ({
  page,
}, info) => {
  await mockApi(page, () => ({ status: 200, body: success() }));
  await page.goto('/manage/projects/12/settlement');
  await expect(page.getByTestId('settlement-net')).toHaveText('169,200원');
  await expect(page.getByText('수령인: 테스트 대표')).toBeVisible();
  await expect(page.getByText(/180,000원 × 6% = 10,800원/)).toBeVisible();
  await expect(page.getByRole('table')).toContainText('정산');
  await expect(page.getByTestId('release-button')).toBeVisible();
  await page.screenshot({
    path: info.outputPath('team-settlement-paid-contract.png'),
    fullPage: true,
  });
});

test('계약 화면: 환불 완료 건수·실패 안내·새로고침·0건 처리', async ({
  page,
}, info) => {
  const body = success();
  body.status = 'FAILED';
  body.confirmedAmount = 90000;
  body.jobs = [
    { jobType: 'REFUND', status: 'PARTIAL_FAIL', startedAt: now, endedAt: now },
  ];
  body.settlement = null;
  body.refundProgress = { total: 3, done: 1, pending: 1, failed: 1 };
  await mockApi(page, () => ({ status: 200, body }));
  await page.goto('/manage/projects/12/settlement');
  await expect(page.getByTestId('settlement-refund-progress')).toHaveText(
    '환불 완료 1 / 전체 3건',
  );
  await expect(
    page.getByRole('progressbar', { name: '환불 완료율' }),
  ).toHaveAttribute('aria-valuenow', '33');
  await expect(
    page.getByText('실패한 환불은 관리자가 확인 후 재처리합니다.'),
  ).toBeVisible();
  await page.screenshot({
    path: info.outputPath('team-refund-progress-contract.png'),
    fullPage: true,
  });
  body.refundProgress = { total: 3, done: 3, pending: 0, failed: 0 };
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(page.getByTestId('settlement-refund-progress')).toHaveText(
    '환불 완료 3 / 전체 3건',
  );
  body.refundProgress = { total: 0, done: 0, pending: 0, failed: 0 };
  body.confirmedAmount = 0;
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(page.getByText('반환할 후원금이 없습니다.')).toBeVisible();
  await expect(
    page.getByRole('progressbar', { name: '환불 완료율' }),
  ).toHaveCount(0);
});

test('계약 화면: A 출시 등록 후 프로젝트·정산 캐시를 함께 갱신한다', async ({ page }) => {
  const body = success();
  await mockApi(page, () => ({ status: 200, body }));
  await page.route('**/api/manage/projects/12/release', async route => {
    expect(route.request().postDataJSON()).toEqual({ releaseUrl: 'https://example.com/released' });
    body.status = 'RELEASED'; body.releasedAt = now; body.releaseUrl = 'https://example.com/released';
    await route.fulfill({ json: { status: 'RELEASED', releasedAt: now } });
  });
  await page.goto('/manage/projects/12/settlement');
  await page.getByLabel('출시·공개 URL (선택)').fill('https://example.com/released');
  await page.getByTestId('release-button').click();
  await page.getByRole('dialog').getByRole('button', { name: '확인', exact: true }).click();
  await expect(page.getByText('출시·공개가 등록되었습니다.')).toBeVisible();
  await expect(page.getByText('출시·공개가 완료되었습니다.')).toBeVisible();
  await expect(page.getByRole('link', { name: '출시·공개 링크 보기' })).toHaveAttribute('href', body.releaseUrl!);
  await expect(page.getByTestId('release-button')).toHaveCount(0);
});

test('계약 화면: 판정 전·반려·지급 실패·출시 정보와 안전한 링크', async ({
  page,
}) => {
  const body = success();
  body.status = 'ONGOING';
  body.confirmedAmount = null;
  body.judgedAt = null;
  body.settlement = null;
  body.jobs = [];
  await mockApi(page, () => ({ status: 200, body }));
  await page.goto('/manage/projects/12/settlement');
  await expect(page.getByText('모집 종료 후 결과가 표시됩니다.')).toBeVisible();
  await expect(page.getByText('판정 전', { exact: true })).toBeVisible();
  body.status = 'REJECTED';
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(
    page.getByText(
      '심사에서 반려된 프로젝트입니다. 펀딩 정산 대상이 아닙니다.',
    ),
  ).toBeVisible();
  Object.assign(body, success());
  body.isLeader = false;
  body.settlement!.status = 'FAILED';
  body.settlement!.paidAt = null;
  body.settlement!.lastError = 'internal test detail';
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(
    page.getByText('지급 실패 — 관리자 확인 중입니다.'),
  ).toBeVisible();
  await expect(
    page.getByText('대표만 출시·공개를 등록할 수 있습니다.'),
  ).toBeVisible();
  await expect(page.getByText('internal test detail')).toHaveCount(0);
  body.status = 'RELEASED';
  body.releasedAt = now;
  body.releaseUrl = 'javascript:alert(1)';
  body.settlement!.status = 'PENDING';
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(page.getByText('출시·공개가 등록되었습니다.')).toBeVisible();
  await expect(
    page.getByRole('link', { name: '출시·공개 링크 보기' }),
  ).toHaveCount(0);
  body.releaseUrl = 'https://example.com/product';
  await page.getByRole('button', { name: '새로고침' }).click();
  await expect(
    page.getByRole('link', { name: '출시·공개 링크 보기' }),
  ).toHaveAttribute('href', body.releaseUrl);
});

test('계약 화면: 접근 거부는 금액을 숨기고 재조회할 수 있다', async ({
  page,
}) => {
  let allowed = false;
  await mockApi(page, () =>
    allowed
      ? { status: 200, body: success() }
      : {
          status: 403,
          body: { code: 'FORBIDDEN', message: '권한이 없습니다.' },
        },
  );
  await page.goto('/manage/projects/12/settlement');
  await expect(page.getByRole('alert')).toContainText('권한이 없습니다.');
  await expect(page.getByTestId('settlement-net')).toHaveCount(0);
  allowed = true;
  await page.getByRole('button', { name: '다시 시도' }).click();
  await expect(page.getByTestId('settlement-net')).toBeVisible();
});

test('계약 화면: 잘못된 ID는 금융 API를 호출하지 않는다', async ({ page }) => {
  let calls = 0;
  await mockApi(
    page,
    () => ({ status: 200, body: success() }),
    () => calls++,
  );
  await page.goto('/manage/projects/not-a-number/settlement');
  await expect(
    page.getByRole('heading', { name: '페이지를 찾을 수 없습니다' }),
  ).toBeVisible();
  expect(calls).toBe(0);
});
