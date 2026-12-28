import { defineConfig } from '@playwright/test'

const channel = process.env.PW_CHANNEL?.trim() || undefined

export default defineConfig({
  testDir: './tests',
  // 共享同一套演示库，串行执行避免并发下单/结算相互干扰
  fullyParallel: false,
  workers: 1,
  timeout: 90_000,
  expect: { timeout: 10_000 },
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: process.env.E2E_USER_URL ?? 'http://localhost:5173',
    timezoneId: 'Asia/Shanghai',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    ...(channel ? { channel } : {})
  }
})
