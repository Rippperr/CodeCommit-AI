import { defineConfig } from '@playwright/test'

const origin = 'http://127.0.0.1:4179'

export default defineConfig({
  testDir: './tests/browser',
  testMatch: '**/*.spec.ts',
  retries: 0,
  workers: 1,
  timeout: 30_000,
  expect: { timeout: 5_000 },
  use: { baseURL: origin, serviceWorkers: 'block' },
  projects: [
    { name: 'chromium', use: { browserName: 'chromium' } },
    { name: 'firefox', use: { browserName: 'firefox' } },
    { name: 'webkit', use: { browserName: 'webkit' } },
  ],
  webServer: {
    command: 'node node_modules/vite/bin/vite.js preview --host 127.0.0.1 --port 4179 --strictPort',
    url: origin,
    timeout: 30_000,
    reuseExistingServer: false,
  },
})
