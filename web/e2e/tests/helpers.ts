import { expect, type APIRequestContext, type Locator, type Page } from '@playwright/test'
import { Client } from 'pg'

export const USER_URL = process.env.E2E_USER_URL ?? 'http://localhost:5173'
export const ADMIN_URL = process.env.E2E_ADMIN_URL ?? 'http://localhost:5174/admin'
export const API_URL = process.env.E2E_API_URL ?? 'http://localhost:8080'
export const DB_URL = process.env.E2E_DB_URL ?? 'postgresql://shop:shop_dev_pw@127.0.0.1:5433/shop_e2e'

export const DEMO_USER = { loginName: '13800000001', password: 'User@123456' }
export const DEMO_MERCHANT1 = { loginName: 'merchant1', password: 'Merchant@123456' }
export const DEMO_MERCHANT2 = { loginName: 'merchant2', password: 'Merchant@123456' }
export const DEMO_ERP_WH = { loginName: 'erp_wh', password: 'Staff@123456' }
export const DEMO_ADMIN = { loginName: 'admin', password: 'Admin@123456' }

export function yesterday(): string {
  const d = new Date()
  d.setDate(d.getDate() - 1)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

export async function loginUser(page: Page) {
  await page.goto('/login')
  await page.getByPlaceholder('手机号 / 登录名').fill(DEMO_USER.loginName)
  await page.getByPlaceholder('密码', { exact: true }).fill(DEMO_USER.password)
  await page.getByRole('button', { name: '登录', exact: true }).click()
  await expect(page.getByRole('button', { name: '退出', exact: true })).toBeVisible({ timeout: 15_000 })
}

export async function loginAdmin(page: Page, account: { loginName: string; password: string }) {
  await page.goto(`${ADMIN_URL}/login`)
  await page.getByPlaceholder('请输入账号').fill(account.loginName)
  await page.getByPlaceholder('请输入密码').fill(account.password)
  await page.locator('button.submit-btn').click()
  await expect(page.locator('.portal-badge')).toBeVisible({ timeout: 15_000 })
  await expect(page).not.toHaveURL(/\/login/)
}

export async function confirmMessageBox(page: Page) {
  const box = page.locator('.el-message-box')
  await expect(box).toBeVisible()
  await box.locator('.el-message-box__btns .el-button--primary').click()
  await expect(box).toBeHidden()
}

/** 通过公开目录接口按名称解析演示商品 ID，避免硬编码自增 ID。 */
export async function findSpuId(request: APIRequestContext, name: string): Promise<number> {
  const res = await request.get(`${API_URL}/api/catalog/spus`, { params: { keyword: name, pageSize: 20 } })
  expect(res.ok(), `查询商品失败: ${name}`).toBeTruthy()
  const body = await res.json()
  const spu = (body.data?.list ?? []).find((p: { name: string }) => p.name === name)
  if (!spu) {
    throw new Error(`未找到演示商品：${name}`)
  }
  return spu.id as number
}

async function pickRegionOption(page: Page, dialog: Locator, index: number, preferred?: string) {
  const select = dialog.locator('.region-row .el-select').nth(index)
  const wrapper = select.locator('.el-select__wrapper')
  if (await wrapper.count()) {
    await wrapper.first().click()
  } else {
    await select.click()
  }
  const dropdown = page.locator('.el-select-dropdown:visible').last()
  await expect(dropdown).toBeVisible()
  if (preferred) {
    const preferredItem = dropdown.locator('.el-select-dropdown__item', { hasText: preferred }).first()
    if (await preferredItem.count()) {
      await preferredItem.click()
      await expect(dropdown).toBeHidden()
      return
    }
  }
  await dropdown.locator('.el-select-dropdown__item').first().click()
  await expect(dropdown).toBeHidden()
}

async function ensureAddress(page: Page) {
  await expect(page.locator('.checkout-page')).toBeVisible()
  await expect(page.locator('.co-item').first()).toBeVisible()
  if ((await page.locator('.address-item').count()) === 0) {
    await page.locator('.addr-head button').click()
    const dialog = page.locator('.el-dialog', { hasText: '新增收货地址' })
    await expect(dialog).toBeVisible()
    await dialog.getByPlaceholder('收货人姓名').fill('测试收货人')
    await dialog.getByPlaceholder('11 位手机号').fill('13800001111')
    await pickRegionOption(page, dialog, 0, '广东省')
    await pickRegionOption(page, dialog, 1, '深圳市')
    await pickRegionOption(page, dialog, 2, '南山区')
    await dialog.getByPlaceholder('街道、门牌号等').fill('测试路 1 号')
    await dialog.getByRole('button', { name: '保存', exact: true }).click()
    await expect(dialog).toBeHidden()
    await expect(page.locator('.address-item').first()).toBeVisible()
  }
  await expect(page.locator('.address-item.active')).toBeVisible()
}

export interface CreatedOrder {
  orderNo: string
  spuId: number
}

/**
 * 下单主链路：登录 → 商品详情 → 立即购买 → 结算页（首次补充地址）→ 提交订单 → 余额支付。
 * 返回订单号，供售后/结算链路复用。
 */
export async function createPaidOrder(
  page: Page,
  request: APIRequestContext,
  productName: string
): Promise<CreatedOrder> {
  await loginUser(page)
  const spuId = await findSpuId(request, productName)
  await page.goto(`/product/${spuId}`)
  await expect(page.locator('.d-info, .d-main').first()).toBeVisible({ timeout: 15_000 })
  const buyNow = page.getByRole('button', { name: '立即购买', exact: true })
  await expect(buyNow).toBeEnabled({ timeout: 15_000 })
  await buyNow.click()
  await page.waitForURL(/\/checkout/, { timeout: 15_000 })
  await ensureAddress(page)

  await page.locator('.submit-btn').click()
  await page.waitForURL(/\/pay\/ORD/, { timeout: 15_000 })
  const orderNo = new URL(page.url()).pathname.split('/pay/')[1]

  const balance = page.locator('.channel', { hasText: '余额支付' })
  await expect(balance).toBeEnabled()
  await balance.click()
  await page.getByRole('button', { name: /立即支付/ }).click()
  await page.waitForURL(new RegExp(`/orders/${orderNo}`), { timeout: 15_000 })
  await expect(page.locator('.status-pill')).toContainText('待发货')

  return { orderNo, spuId }
}

/** 成交入账后回拨账本日期到昨天，便于平台端按“昨天”手动补跑结算（仅用于 E2E 夹具）。 */
export async function backdateOrderLedger(orderNo: string) {
  const client = new Client({ connectionString: DB_URL })
  await client.connect()
  try {
    const res = await client.query(
      "UPDATE merchant_ledger SET created_at = created_at - interval '1 day' WHERE order_id = (SELECT id FROM trade_order WHERE order_no = $1)",
      [orderNo]
    )
    expect(res.rowCount, `订单 ${orderNo} 未找到可回拨的账本记录`).toBeGreaterThan(0)
  } finally {
    await client.end()
  }
}
