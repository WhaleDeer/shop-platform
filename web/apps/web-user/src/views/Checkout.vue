<template>
  <div class="page checkout-page" v-loading="loading">
    <div class="page-head"><h2>确认订单</h2><span>请核对收货信息与金额</span></div>

    <div class="co-layout">
      <div class="co-main">
        <section class="co-card addr-card">
          <div class="addr-head">
            <AppIcon name="loc" class="addr-ic" />
            <strong>收货地址</strong>
            <el-button size="small" @click="addressDialog = true">新增地址</el-button>
          </div>
          <div v-if="addresses.length" class="address-list">
            <div
              v-for="a in addresses"
              :key="a.id"
              class="address-item"
              :class="{ active: selectedAddressId === a.id }"
              @click="selectedAddressId = a.id"
            >
              <div class="addr-line">
                <strong>{{ a.receiver }}</strong>
                <span class="muted">{{ a.phone }}</span>
                <span v-if="a.isDefault" class="tag tag-red">默认</span>
              </div>
              <div class="muted addr-text">{{ a.province }}{{ a.city }}{{ a.district }}{{ a.detail }}</div>
            </div>
          </div>
          <el-empty v-else description="还没有收货地址，请先新增" :image-size="60" />
        </section>

        <section v-for="g in groups" :key="g.merchantId" class="co-card co-group">
          <div class="co-shop">
            <AppIcon name="shop" class="shop-ic" />
            <strong>{{ g.shopName }}</strong>
          </div>
          <div v-for="it in g.items" :key="it.skuId" class="co-item">
            <div class="co-item-img">
              <img v-if="it.skuImage || skuImage(it.skuId)" :src="(it.skuImage || skuImage(it.skuId)) || undefined" :alt="it.spuName">
              <span v-else>{{ it.spuName.slice(0, 2) }}</span>
            </div>
            <div class="co-item-info">
              <div class="nm">{{ it.spuName }}</div>
              <span class="sp">{{ it.skuName }} × {{ it.quantity }}</span>
            </div>
            <div class="co-item-amt">¥{{ it.itemAmount }}</div>
          </div>
          <div class="co-amounts">
            <div class="ar"><span>商品金额</span><span>¥{{ g.itemAmount }}</span></div>
            <div v-if="Number(g.promotionReduce) > 0" class="ar">
              <span>满减活动{{ g.promotionName ? `（${g.promotionName}）` : '' }}</span>
              <span class="discount">-¥{{ g.promotionReduce }}</span>
            </div>
            <div class="ar coupon-row">
              <span>优惠券</span>
              <el-select
                v-model="couponSelection[g.merchantId]"
                placeholder="不使用优惠券"
                clearable
                size="small"
                class="coupon-select"
                @change="onCouponChange(g)"
              >
                <el-option
                  v-for="c in couponsFor(g)"
                  :key="c.id"
                  :label="couponLabel(c)"
                  :value="c.id"
                />
              </el-select>
            </div>
            <div v-if="couponDiscountFor(g) > 0" class="ar">
              <span>优惠券抵扣</span>
              <span class="discount">-¥{{ couponDiscountFor(g).toFixed(2) }}</span>
            </div>
            <div class="co-total"><span>应付</span><span class="price">¥{{ groupPayable(g) }}</span></div>
          </div>
        </section>

        <div class="co-note">
          <AppIcon name="shield" />提交订单后前往收银台，选择模拟支付宝 / 模拟微信 / 钱包余额支付
        </div>
      </div>

      <aside class="co-side">
        <h3>订单摘要</h3>
        <div class="side-row"><span>商品总额</span><strong>¥{{ goodsTotal }}</strong></div>
        <div class="side-row"><span>运费</span><strong>¥0.00</strong></div>
        <div class="side-row"><span>优惠</span><strong class="red">-¥{{ discountTotal }}</strong></div>
        <div class="side-total"><span>应付总额</span><span class="price">¥{{ totalPayable }}</span></div>
        <el-button type="primary" size="large" class="submit-btn" :loading="submitting" :disabled="!groups.length" @click="submit">
          提交订单
        </el-button>
        <p class="agree">提交订单即表示同意《交易服务协议》，支付为模拟支付。</p>
      </aside>
    </div>

    <div v-if="groups.length" class="co-mbar">
      <div class="m-total">合计应付<strong>¥{{ totalPayable }}</strong></div>
      <el-button type="primary" :loading="submitting" @click="submit">提交订单</el-button>
    </div>

    <el-dialog v-model="addressDialog" title="新增收货地址" width="92%" style="max-width: 460px">
      <el-form :model="addrForm" label-position="top">
        <el-form-item label="收货人"><el-input v-model="addrForm.receiver" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="addrForm.phone" maxlength="11" placeholder="11 位手机号" /></el-form-item>
        <el-form-item label="省 / 市 / 区">
          <div class="region-row">
            <el-input v-model="addrForm.province" placeholder="省" />
            <el-input v-model="addrForm.city" placeholder="市" />
            <el-input v-model="addrForm.district" placeholder="区" />
          </div>
        </el-form-item>
        <el-form-item label="详细地址"><el-input v-model="addrForm.detail" /></el-form-item>
        <el-form-item><el-checkbox v-model="addrForm.isDefault">设为默认地址</el-checkbox></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addressDialog = false">取消</el-button>
        <el-button type="primary" :loading="addressSaving" @click="createAddress">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type AddressItem, type CartItem, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import { useCartStore } from '@/stores/cart'
import AppIcon from '@/components/AppIcon.vue'

interface PreviewItem {
  skuId: number
  spuName: string
  skuName: string
  skuImage?: string | null
  itemAmount: string
  quantity: number
}

interface PreviewGroup {
  merchantId: number
  shopName: string
  items: PreviewItem[]
  itemAmount: string
  promotionId: number | null
  promotionName: string | null
  promotionReduce: string
  payable: string
}

interface PreviewResult {
  groups: PreviewGroup[]
  defaultAddress: AddressItem | null
}

interface CouponItem {
  id: number
  merchantId: number | null
  shopName: string | null
  name: string
  type: string
  thresholdAmount: string
  discountAmount: string | null
  discountRate: string | null
  maxDiscountAmount: string | null
  expireAt?: string
  couponStatus?: string
}

const route = useRoute()
const router = useRouter()
const cart = useCartStore()
const buyNowSkuId = computed(() => {
  const n = Number(route.query.skuId)
  return Number.isInteger(n) && n > 0 ? n : null
})
const buyNowQty = computed(() => Math.max(1, Math.floor(Number(route.query.quantity) || 1)))
const loading = ref(false)
const submitting = ref(false)
const addressSaving = ref(false)
const cartItems = ref<CartItem[]>([])
const groups = ref<PreviewGroup[]>([])
const addresses = ref<AddressItem[]>([])
const coupons = ref<CouponItem[]>([])
const selectedAddressId = ref<number | undefined>(undefined)
const couponSelection = reactive<Record<number, number | undefined>>({})
const addressDialog = ref(false)
const addrForm = reactive({ receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: false })

const goodsTotal = computed(() => groups.value.reduce((sum, g) => sum + Number(g.itemAmount), 0).toFixed(2))
const discountTotal = computed(() => (Number(goodsTotal.value) - Number(totalPayable.value)).toFixed(2))

function selectedByOtherGroup(couponId: number, merchantId: number) {
  return groups.value.some((o) => o.merchantId !== merchantId && couponSelection[o.merchantId] === couponId)
}

function onCouponChange(g: PreviewGroup) {
  const id = couponSelection[g.merchantId]
  if (!id) {
    return
  }
  const chosen = coupons.value.find((x) => x.id === id)
  if (chosen && chosen.merchantId === null) {
    // 平台券全店通用且只能使用一次：选中后清掉其他分组上的同一张券
    for (const o of groups.value) {
      if (o.merchantId !== g.merchantId && couponSelection[o.merchantId] === id) {
        delete couponSelection[o.merchantId]
      }
    }
  }
}

function couponsFor(g: PreviewGroup) {
  const now = Date.now()
  return coupons.value.filter((c) => {
    if (c.couponStatus && c.couponStatus !== 'ACTIVE') {
      return false
    }
    if (c.expireAt && new Date(c.expireAt).getTime() <= now) {
      return false
    }
    if (c.merchantId !== null && c.merchantId !== g.merchantId) {
      return false
    }
    if (c.merchantId === null && selectedByOtherGroup(c.id, g.merchantId)) {
      return false
    }
    return Number(c.thresholdAmount) <= Number(g.itemAmount)
  })
}

function couponLabel(c: CouponItem) {
  if (c.type === 'FIXED') {
    return `${c.name}（满${Number(c.thresholdAmount)}减${Number(c.discountAmount ?? 0)}）`
  }
  return `${c.name}（${Number(c.discountRate) * 10}折）`
}

function couponDiscountCents(g: PreviewGroup): number {
  const couponId = couponSelection[g.merchantId]
  if (!couponId) {
    return 0
  }
  const c = coupons.value.find((x) => x.id === couponId)
  if (!c) {
    return 0
  }
  const itemCents = Math.round(Number(g.itemAmount) * 100)
  let rawCents = 0
  if (c.type === 'FIXED') {
    rawCents = Math.max(0, Math.round(Number(c.discountAmount ?? 0) * 100))
  } else {
    const rateBp = Math.round(Number(c.discountRate ?? 0) * 10000)
    rawCents = Math.floor((itemCents * (10000 - rateBp) + 5000) / 10000)
    if (c.maxDiscountAmount) {
      rawCents = Math.min(rawCents, Math.round(Number(c.maxDiscountAmount) * 100))
    }
  }
  const promo = Math.round(Number(g.promotionReduce) * 100)
  const maxDiscountCents = Math.max(0, itemCents - 1)
  return Math.min(Math.max(0, rawCents), Math.max(0, maxDiscountCents - promo))
}

function couponDiscountFor(g: PreviewGroup): number {
  return couponDiscountCents(g) / 100
}

function groupPayable(g: PreviewGroup): string {
  const itemCents = Math.round(Number(g.itemAmount) * 100)
  const promo = Math.round(Number(g.promotionReduce) * 100)
  const maxDiscountCents = Math.max(0, itemCents - 1)
  const totalDiscount = Math.min(promo + couponDiscountCents(g), maxDiscountCents)
  return ((itemCents - totalDiscount) / 100).toFixed(2)
}

const totalPayable = computed(() => groups.value.reduce((sum, g) => sum + Number(groupPayable(g)), 0).toFixed(2))

function skuImage(skuId: number): string | null {
  return cartItems.value.find((item) => item.skuId === skuId)?.skuImage ?? null
}

async function loadAddresses(preferId?: number) {
  addresses.value = await http.get<AddressItem[]>('/user/addresses')
  const preferred = preferId ? addresses.value.find((a) => a.id === preferId) : undefined
  const def = preferred ?? addresses.value.find((a) => a.isDefault) ?? addresses.value[0]
  selectedAddressId.value = def?.id
}

async function loadCoupons() {
  const mine = await http.get<PageResult<CouponItem>>('/user/coupons/mine', { params: { status: 'UNUSED', pageSize: 100 } })
  coupons.value = mine.list
}

async function load() {
  loading.value = true
  try {
    if (buyNowSkuId.value) {
      const preview = await http.post<PreviewResult>('/orders/preview', {
        items: [{ skuId: buyNowSkuId.value, quantity: buyNowQty.value }],
      })
      groups.value = preview.groups
      cartItems.value = []
    } else {
      await cart.load(true)
      const all = cart.items
      cartItems.value = all.filter((i) => i.checked && i.spuStatus === 'ON_SALE' && i.skuStatus === 'ENABLE'
        && i.merchantStatus === 'APPROVED' && i.openStatus === 'OPEN' && i.availableStock >= i.quantity)
      if (!cartItems.value.length) {
        ElMessage.warning('没有可结算的商品')
        await router.replace('/cart')
        return
      }
      const preview = await http.post<PreviewResult>('/orders/preview', {
        items: cartItems.value.map((i) => ({ skuId: i.skuId, quantity: i.quantity })),
      })
      groups.value = preview.groups
    }
    await loadAddresses()
    await loadCoupons()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function createAddress() {
  if (!addrForm.receiver.trim() || !addrForm.province.trim() || !addrForm.city.trim()
      || !addrForm.district.trim() || !addrForm.detail.trim()) {
    ElMessage.warning('请填写完整的收货人、省市区和详细地址')
    return
  }
  if (!/^1\d{10}$/.test(addrForm.phone.trim())) {
    ElMessage.warning('请输入正确的 11 位手机号')
    return
  }
  addressSaving.value = true
  try {
    const created = await http.post<AddressItem>('/user/addresses', { ...addrForm, phone: addrForm.phone.trim() })
    addressDialog.value = false
    Object.assign(addrForm, { receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: false })
    await loadAddresses(created.id)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    addressSaving.value = false
  }
}

async function submit() {
  if (!selectedAddressId.value) {
    ElMessage.warning('请选择收货地址')
    return
  }
  submitting.value = true
  try {
    const couponList = groups.value
      .filter((g) => couponSelection[g.merchantId])
      .map((g) => ({ merchantId: g.merchantId, userCouponId: couponSelection[g.merchantId] as number }))
    const submitItems = buyNowSkuId.value
      ? [{ skuId: buyNowSkuId.value, quantity: buyNowQty.value }]
      : cartItems.value.map((i) => ({ skuId: i.skuId, quantity: i.quantity }))
    const data = await http.post<{ orderNos: string[] }>('/orders', {
      items: submitItems,
      addressId: selectedAddressId.value,
      coupons: couponList,
    })
    if (!buyNowSkuId.value) {
      for (const item of cartItems.value) {
        try {
          await http.delete(`/cart/items/${item.id}`)
          cart.removeItem(item.id)
        } catch {
          // 清理购物车失败不阻塞下单结果
        }
      }
    }
    ElMessage.success(`已生成 ${data.orderNos.length} 个订单`)
    await router.replace({ path: '/orders', query: { status: 'PENDING_PAY' } })
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '下单失败')
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.co-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 284px;
  align-items: start;
  gap: 12px;
}

.co-main {
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
}

.co-card {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.addr-card {
  padding: 12px 14px;
  border-top: 2px solid var(--brand);
}

.addr-head {
  display: flex;
  align-items: center;
  gap: 7px;
  margin-bottom: 8px;
  font-size: var(--font-sm);
}

.addr-head .el-button {
  margin-left: auto;
}

.addr-ic {
  color: var(--brand);
  font-size: 16px;
}

.address-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.address-item {
  padding: 9px 10px;
  border: 1px solid var(--color-border-strong);
  border-radius: 4px;
  cursor: pointer;
}

.address-item:hover {
  border-color: rgba(225, 37, 27, 0.45);
}

.address-item.active {
  border-color: var(--brand);
  background: var(--brand-soft);
}

.addr-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: var(--font-sm);
}

.addr-line .muted {
  font-size: var(--font-xs);
}

.addr-text {
  margin-top: 4px;
  font-size: var(--font-xs);
  line-height: 1.5;
}

.co-group {
  overflow: hidden;
}

.co-shop {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 9px 14px;
  border-bottom: 1px solid var(--color-border);
  font-size: var(--font-sm);
}

.shop-ic {
  color: var(--brand);
  font-size: 14px;
}

.co-item {
  display: grid;
  grid-template-columns: 52px minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  font-size: var(--font-sm);
}

.co-item + .co-item {
  border-top: 1px dashed var(--color-border);
}

.co-item-img {
  width: 52px;
  height: 52px;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  overflow: hidden;
  background: var(--surface-muted);
  color: var(--text-4);
  font-size: 11px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.co-item-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.co-item-info {
  min-width: 0;
}

.co-item-info .nm {
  line-height: 1.45;
}

.co-item-info .sp {
  display: block;
  margin-top: 2px;
  font-size: 11px;
  color: var(--color-muted);
}

.co-item-amt {
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}

.co-amounts {
  padding: 8px 14px 11px;
  border-top: 1px dashed var(--color-border);
  font-size: var(--font-xs);
  color: var(--text-2);
}

.co-amounts .ar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 3px 0;
}

.co-amounts .ar > span:last-child {
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}

.co-amounts .ar .discount {
  color: var(--brand);
}

.coupon-select {
  width: 220px;
}

.co-total {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px solid var(--color-border);
  font-size: var(--font-sm);
  font-weight: 600;
}

.co-total .price {
  font-size: 18px;
  font-weight: 800;
}

.co-note {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 9px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  font-size: var(--font-xs);
  color: var(--text-2);
}

.co-note .app-icon {
  color: var(--brand);
}

.co-side {
  position: sticky;
  top: 56px;
  padding: 13px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.co-side h3 {
  margin: 0 0 9px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--color-border);
  font-size: var(--font-md);
}

.side-row {
  display: flex;
  justify-content: space-between;
  padding: 4px 0;
  font-size: 12.5px;
  color: var(--text-2);
}

.side-row strong {
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}

.side-row .red {
  color: var(--brand);
}

.side-total {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-top: 7px;
  padding-top: 9px;
  border-top: 1px solid var(--color-border);
  font-size: var(--font-sm);
}

.side-total .price {
  font-size: 24px;
  font-weight: 800;
}

.submit-btn {
  width: 100%;
  height: 42px;
  margin-top: 11px;
}

.agree {
  margin: 8px 0 0;
  font-size: 11px;
  line-height: 1.5;
  color: var(--color-muted);
}

.co-mbar {
  display: none;
}

.region-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

@media (max-width: 767px) {
  .checkout-page {
    padding-bottom: 16px;
  }

  .co-layout {
    grid-template-columns: 1fr;
    gap: 8px;
  }

  .co-side {
    display: none;
  }

  .addr-card {
    padding: 10px 11px;
  }

  .address-list {
    grid-template-columns: 1fr;
  }

  .co-shop {
    padding: 8px 10px;
    font-size: var(--font-xs);
  }

  .co-item {
    grid-template-columns: 44px minmax(0, 1fr) auto;
    gap: 7px;
    padding: 8px 10px;
  }

  .co-item-img {
    width: 44px;
    height: 44px;
  }

  .co-item-info .nm {
    font-size: var(--font-xs);
  }

  .co-amounts {
    padding: 7px 10px 9px;
    font-size: 11px;
  }

  .coupon-select {
    width: 160px;
  }

  .co-total {
    font-size: var(--font-xs);
  }

  .co-total .price {
    font-size: 16px;
  }

  .co-mbar {
    position: sticky;
    bottom: 0;
    z-index: 50;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    margin-top: 8px;
    padding: 8px 10px;
    border-top: 1px solid var(--color-border);
    background: var(--surface);
  }

  .m-total {
    font-size: 11px;
    line-height: 1.3;
    color: var(--color-muted);
  }

  .m-total strong {
    display: block;
    font-size: 17px;
    color: var(--brand);
    font-variant-numeric: tabular-nums;
  }
}
</style>
