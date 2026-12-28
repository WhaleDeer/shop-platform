import { expect, test } from '@playwright/test'
import {
  ADMIN_URL,
  DEMO_ADMIN,
  DEMO_ERP_WH,
  DEMO_MERCHANT1,
  backdateOrderLedger,
  confirmMessageBox,
  createPaidOrder,
  loginAdmin,
  yesterday
} from './helpers'

test.describe('财务结算主链路', () => {
  test('下单支付 → ERP 发货 → 用户确认收货 → 平台补跑结算 → 确认 → 打款', async ({ page, request, browser }) => {
    const { orderNo } = await createPaidOrder(page, request, '漫步者蓝牙耳机')

    // ERP 仓管（数码优选）发货；后台角色各用独立上下文，避免 localStorage 共用登录态
    const erpContext = await browser.newContext({ timezoneId: 'Asia/Shanghai' })
    const adminPage = await erpContext.newPage()
    await loginAdmin(adminPage, DEMO_ERP_WH)
    await adminPage.goto(`${ADMIN_URL}/erp/shipments`)
    const pendingRow = adminPage.locator('tr', { hasText: orderNo })
    await expect(pendingRow).toBeVisible({ timeout: 15_000 })
    await pendingRow.getByRole('button', { name: '发货', exact: true }).click()
    const shipDialog = adminPage.locator('.el-dialog', { hasText: '订单发货' })
    await expect(shipDialog).toBeVisible()
    await shipDialog.getByPlaceholder('请输入运单号').fill(`SF${orderNo}`)
    await shipDialog.getByRole('button', { name: '确认发货', exact: true }).click()
    await expect(shipDialog).toBeHidden()
    await erpContext.close()

    // 用户确认收货 → 订单完成并入商家账本
    await page.goto(`/orders/${orderNo}`)
    await expect(page.locator('.status-pill')).toHaveText('已发货')
    await page.getByRole('button', { name: '确认收货', exact: true }).click()
    await confirmMessageBox(page)
    await expect(page.locator('.status-pill')).toHaveText('已完成', { timeout: 15_000 })

    // 将账本入账日回拨到昨天，使平台可以按“昨天”手动补跑结算
    await backdateOrderLedger(orderNo)

    // 平台管理员补跑昨天结算并完成确认、打款
    const platformContext = await browser.newContext({ timezoneId: 'Asia/Shanghai' })
    const platform = await platformContext.newPage()
    await loginAdmin(platform, DEMO_ADMIN)
    await platform.goto(`${ADMIN_URL}/platform/finance/settlements`)
    const yest = yesterday()
    await expect(platform.locator('.el-date-editor input')).toHaveValue(yest)
    await platform.getByRole('button', { name: '补跑结算' }).click()
    const row = platform.locator('tr', { hasText: '数码优选' }).filter({ hasText: yest })
    await expect(row).toBeVisible({ timeout: 15_000 })
    await expect(row).toContainText('待确认')

    await row.getByRole('button', { name: '确认', exact: true }).click()
    await confirmMessageBox(platform)
    await expect(row).toContainText('已确认', { timeout: 15_000 })

    await row.getByRole('button', { name: '打款', exact: true }).click()
    await confirmMessageBox(platform)
    await expect(row).toContainText('已打款', { timeout: 15_000 })
    await platformContext.close()

    // 商家财务侧可见结算单已打款
    const merchantContext = await browser.newContext({ timezoneId: 'Asia/Shanghai' })
    const merchantPage = await merchantContext.newPage()
    try {
      await loginAdmin(merchantPage, DEMO_MERCHANT1)
      await merchantPage.goto(`${ADMIN_URL}/finance/settlements`)
      await expect(merchantPage.locator('tr', { hasText: '已打款' }).first()).toBeVisible({ timeout: 15_000 })
    } finally {
      await merchantContext.close()
    }
  })
})
