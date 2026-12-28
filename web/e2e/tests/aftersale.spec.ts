import { expect, test } from '@playwright/test'
import {
  ADMIN_URL,
  DEMO_MERCHANT2,
  confirmMessageBox,
  createPaidOrder,
  loginAdmin
} from './helpers'

test.describe('售后退款主链路', () => {
  test('用户申请仅退款 → 商家同意 → 退款完成且订单已退款', async ({ page, context, request }) => {
    const { orderNo } = await createPaidOrder(page, request, '纯棉圆领 T 恤')

    // 用户在订单详情申请仅退款
    await page.goto(`/orders/${orderNo}`)
    await page.getByRole('button', { name: '申请售后' }).click()
    const dialog = page.locator('.el-dialog', { hasText: '申请售后' })
    await expect(dialog).toBeVisible()
    await dialog.getByPlaceholder('请填写售后原因').fill('E2E 测试：不想要了')
    await dialog.getByRole('button', { name: '提交申请', exact: true }).click()
    await page.waitForURL(/\/after-sales\/AS/, { timeout: 15_000 })
    const afterSaleNo = new URL(page.url()).pathname.split('/after-sales/')[1]
    await expect(page.locator('.as-status-title')).toHaveText('等待商家处理')

    // 商家（服饰小铺）在后台同意售后
    const adminPage = await context.newPage()
    await loginAdmin(adminPage, DEMO_MERCHANT2)
    await adminPage.goto(`${ADMIN_URL}/merchant/after-sales`)
    const row = adminPage.locator('tr', { hasText: orderNo })
    await expect(row).toBeVisible({ timeout: 15_000 })
    await row.getByRole('button', { name: '同意', exact: true }).click()
    await confirmMessageBox(adminPage)
    await expect(row).toContainText('已退款', { timeout: 15_000 })

    // 用户侧售后与订单状态同步为已退款
    await page.reload()
    await expect(page.locator('.as-status-title')).toHaveText('退款已完成')
    await expect(page.locator('.as-hero .el-tag')).toContainText('已退款')
    expect(afterSaleNo).toMatch(/^AS/)

    await page.goto(`/orders/${orderNo}`)
    await expect(page.locator('.status-pill')).toHaveText('已退款')
  })
})
