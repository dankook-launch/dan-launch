import { defineConfig } from '@playwright/test';
if (!process.env.D_E2E_BASE_URL)
  throw new Error('D_E2E_BASE_URL을 지정하세요.');
export default defineConfig({
  testDir: '.',
  testMatch: '*.e2e.ts',
  workers: 1,
  outputDir:
    process.env.D_E2E_OUTPUT_DIR ?? '/tmp/dan-launch-reward-ui-results',
  reporter: [['list']],
  use: {
    baseURL: process.env.D_E2E_BASE_URL,
    viewport: { width: 1440, height: 1000 },
    trace: 'retain-on-failure',
  },
});
