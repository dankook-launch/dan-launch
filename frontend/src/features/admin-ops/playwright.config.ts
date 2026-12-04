import { defineConfig } from '@playwright/test';
if (
  !process.env.D_E2E_BASE_URL ||
  !process.env.D_E2E_PROJECT_ID ||
  !process.env.D_E2E_REFUND_ID
) {
  throw new Error(
    '독립 테스트 DB/앱의 D_E2E_BASE_URL, D_E2E_PROJECT_ID, D_E2E_REFUND_ID를 지정하세요.',
  );
}
export default defineConfig({
  testDir: '.',
  testMatch: '*.e2e.ts',
  workers: 1,
  outputDir:
    process.env.D_E2E_OUTPUT_DIR ?? '/tmp/dan-launch-d-refund-e2e-results',
  reporter: [['list']],
  use: {
    baseURL: process.env.D_E2E_BASE_URL,
    viewport: { width: 1440, height: 1000 },
    trace: 'retain-on-failure',
  },
});
