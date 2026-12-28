import { expect, test } from '@playwright/test'
import { createPaidOrder } from './helpers'

test.describe('下单主链路', () => {
  test('登录 → 商品详情 → 立即购买 → 结算页 → 提交订单 → 余额支付', async ({ page, request }) => {
    const { orderNo } = await createPaidOrder(page, request, '纯棉圆领 T 恤')

    await expect(page).toHaveURL(new RegExp(`/orders/${orderNo}`))
    await expect(page.locator('.status-pill')).toHaveText('待发货')
    await expect(page.getByText('纯棉圆领 T 恤', { exact: false }).first()).toBeVisible()
    await expect(page.getByRole('button', { name: '再次购买' })).toBeVisible()
  })
})
