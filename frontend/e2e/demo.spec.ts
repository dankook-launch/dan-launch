import { test, expect } from '@playwright/test';

/** 전체 시연의 준비 상태를 실제 화면과 OpenAPI로 검사한다. 누락을 skip/성공으로 처리하지 않는다. */
test('통합 시연 선행 계약 진단 (17단계 완료 검증과 별도)', async ({
  page,
  request,
}) => {
  const apiBase =
    process.env.E2E_API_BASE_URL ??
    process.env.E2E_BASE_URL ??
    'http://localhost:8080';
  const response = await request.get(`${apiBase}/v3/api-docs`);
  expect(response.ok(), '서버의 실제 OpenAPI 명세가 필요합니다').toBeTruthy();
  const spec = await response.json();
  const required: Record<string, string[]> = {
    '/api/auth/signup': ['post'],
    '/api/teams': ['post'],
    '/api/teams/{teamId}/projects': ['post'],
    '/api/manage/projects/{projectId}/review-request': ['post'],
    '/api/manage/projects/{projectId}/settlement': ['get'],
    '/api/manage/projects/{projectId}/rewards': ['get'],
    '/api/manage/projects/{projectId}/rewards/bulk': ['post'],
    '/api/admin/integrity': ['get'],
  };
  const normalize = (path: string) => path.replace(/\{[^}]+\}/g, '{}');
  for (const [path, methods] of Object.entries(required)) {
    const actual = Object.keys(spec.paths ?? {}).find(
      (p) => normalize(p) === normalize(path),
    );
    for (const method of methods)
      expect
        .soft(
          actual && spec.paths[actual]?.[method],
          `${method.toUpperCase()} ${path} 누락 — 전체 시연 선행 기능`,
        )
        .toBeTruthy();
  }
  await page.goto('/signup');
  await expect
    .soft(
      page.getByLabel('이메일', { exact: true }),
      'A 회원가입 화면이 아직 비활성화되어 있습니다',
    )
    .toBeEnabled();
  await expect
    .soft(
      page.getByTestId('signup-submit'),
      'A의 공통 계약 testid가 필요합니다',
    )
    .toBeVisible();
});
