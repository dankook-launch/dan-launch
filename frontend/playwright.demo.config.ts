import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './e2e',
  testMatch: 'demo-full.spec.ts',
  fullyParallel: false,
  workers: 1,
  retries: 0, // A completed demo mutates its fixture; retries need another fresh database.
  outputDir: 'test-results/demo-full',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8080',
    viewport: { width: 1440, height: 1000 },
    trace: 'retain-on-failure',
  },
  reporter: [
    ['list'],
    ['json', { outputFile: 'test-results/demo-report.json' }],
  ],
});
