import { expect, test, type Page } from '@playwright/test'
import { createPaidOrder, findSpuId, loginUser } from './helpers'

async function cartBadgeCount(page: Page): Promise<number> {
  const badge = page.locator('.cart-btn .badge')
  if ((await badge.count()) === 0) {
    return 0
  }
  const text = (await badge.first().textContent())?.trim() ?? '0'
  return Number(text) || 0
}

test.describe('用户端体验修复', () => {
  test('首页搜索联想：输入耳机出现建议，按 Enter 进入搜索页', async ({ page }) => {
    await page.goto('/')
    const input = page.locator('.search-wrap input')
    await expect(input).toBeVisible()
    await input.fill('耳机')
    const panel = page.locator('.ss-panel')
    await expect(panel).toBeVisible()
    await expect(panel).toContainText('小米无线蓝牙耳机 Pro')
    await input.press('Enter')
    await page.waitForURL(/\/search\?keyword=/, { timeout: 15_000 })
    await expect(page.locator('.product-grid')).toContainText('小米无线蓝牙耳机 Pro', { timeout: 15_000 })
  })

  test('订单列表店铺链接进入店铺页，订单项链接指向商品详情', async ({ page, request }) => {
    await createPaidOrder(page, request, '无糖气泡水')
    await page.goto('/orders')
    const card = page.locator('.order-card').first()
    await expect(card).toBeVisible({ timeout: 15_000 })
    const shopLink = card.locator('.order-shop')
    await expect(shopLink).toHaveAttribute('href', /\/shop\/\d+/)
    await shopLink.click()
    await page.waitForURL(/\/shop\/\d+/, { timeout: 15_000 })
    await expect(page.locator('.shop-hero')).toBeVisible()
    await expect(page.locator('.product-grid .p-card').first()).toBeVisible({ timeout: 15_000 })

    await page.goto('/orders')
    const productLink = page.locator('.order-card .oi-main').first()
    await expect(productLink).toBeVisible({ timeout: 15_000 })
    await expect(productLink).toHaveAttribute('href', /\/product\/\d+/)
  })

  test('商品收藏与取消：详情页收藏后收藏页可见，取消后消失', async ({ page, request }) => {
    await loginUser(page)
    const spuId = await findSpuId(request, '无糖气泡水')
    await page.goto(`/product/${spuId}`)
    const fav = page.locator('.btn-fav')
    await expect(fav).toBeVisible({ timeout: 15_000 })
    if (await fav.evaluate((el) => el.classList.contains('active'))) {
      await fav.click()
      await expect(fav).not.toHaveClass(/active/)
    }
    await fav.click()
    await expect(page.locator('.el-message', { hasText: '已收藏' }).last()).toBeVisible()
    await expect(fav).toHaveClass(/active/)

    await page.goto('/favorites')
    await expect(page.locator('.product-grid')).toContainText('无糖气泡水', { timeout: 15_000 })
    await page.locator('.product-grid .p-main', { hasText: '无糖气泡水' }).first().click()
    await page.waitForURL(/\/product\/\d+/, { timeout: 15_000 })
    const favAgain = page.locator('.btn-fav')
    await expect(favAgain).toHaveClass(/active/, { timeout: 15_000 })
    await favAgain.click()
    await expect(page.locator('.el-message', { hasText: '已取消收藏' }).last()).toBeVisible()
    await expect(favAgain).not.toHaveClass(/active/)

    await page.goto('/favorites')
    await expect(page.locator('.content')).not.toContainText('无糖气泡水', { timeout: 15_000 })
  })

  test('秒杀规格提示、数量带入弹窗与加入购物车角标', async ({ page, request }) => {
    await loginUser(page)
    const dressId = await findSpuId(request, '雪纺连衣裙')
    await page.goto(`/product/${dressId}`)
    await expect(page.locator('.seckill-notice')).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('.seckill-notice')).toContainText('本次秒杀仅')

    await page.locator('.qty-row .stepper button[aria-label="增加数量"]').click()
    await expect(page.locator('.qty-row .stepper span')).toHaveText('2')

    await page.locator('.d-actions .btn-buy').click()
    const dialog = page.locator('.el-dialog', { hasText: '秒杀抢购' })
    await expect(dialog).toBeVisible()
    await expect(dialog.locator('.el-input-number input')).toHaveValue('2')
    await dialog.getByRole('button', { name: '取消', exact: true }).click()
    await expect(dialog).toBeHidden()

    const cartBtn = page.locator('.d-actions .btn-cart')
    await expect(cartBtn).toBeVisible()
    const before = await cartBadgeCount(page)
    await cartBtn.click()
    await expect(page.locator('.el-message', { hasText: '购物车按日常价结算，秒杀请点击立即抢购' }).last()).toBeVisible()
    await expect.poll(() => cartBadgeCount(page), { timeout: 10_000 }).toBe(before + 2)
  })
})
