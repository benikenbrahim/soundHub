import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './tests',
  workers: 1,
  retries: 0,
  timeout: 150_000,
  outputDir: process.env.SOUNDHUB_RESULTS || 'test-results',
  use: {
    channel: 'chrome',
    launchOptions: { chromiumSandbox: true },
    actionTimeout: 15_000,
    navigationTimeout: 30_000,
  },
})
