<template>
  <div class="page" v-loading="loading">
    <div class="page-title">确认订单</div>

    <div class="card section">
      <div class="section-title">收货地址</div>
      <div v-if="addresses.length" class="address-list">
        <div
          v-for="a in addresses"
          :key="a.id"
          class="address-item"
          :class="{ active: selectedAddressId === a.id }"
          @click="selectedAddressId = a.id"
        >
          <div><strong>{{ a.receiver }}</strong> {{ a.phone }} <el-tag v-if="a.isDefault" size="small" type="success">默认</el-tag></div>
          <div class="muted">{{ a.province }}{{ a.city }}{{ a.district }}{{ a.detail }}</div>
        </div>
      </div>
      <el-empty v-else description="还没有收货地址" :image-size="60" />
      <el-button size="small" style="margin-top: 8px" @click="addressDialog = true">新增地址</el-button>
    </div>

    <div v-for="g in groups" :key="g.merchantId" class="card section">
      <div class="section-title">{{ g.shopName }}</div>
      <div v-for="it in g.items" :key="it.skuId" class="item-row">
        <div class="item-name ellipsis">{{ it.spuName }}（{{ it.skuName }}） × {{ it.quantity }}</div>
        <div>¥{{ it.itemAmount }}</div>
      </div>
      <div class="amount-row"><span class="muted">商品金额</span><span>¥{{ g.itemAmount }}</span></div>
      <div v-if="Number(g.promotionReduce) > 0" class="amount-row">
        <span class="muted">满减活动（{{ g.promotionName }}）</span><span class="discount">-¥{{ g.promotionReduce }}</span>
      </div>
      <div class="amount-row">
        <span class="muted">优惠券</span>
        <el-select v-model="couponSelection[g.merchantId]" placeholder="不使用优惠券" clearable size="small" style="width: 220px">
          <el-option
            v-for="c in couponsFor(g)"
            :key="c.id"
            :label="couponLabel(c)"
            :value="c.id"
          />
        </el-select>
      </div>
      <div class="amount-row total-row">
        <span>应付</span>
        <span class="price">¥{{ groupPayable(g) }}</span>
      </div>
    </div>

    <div v-if="groups.length" class="card submit-bar">
      <div>合计应付：<span class="price">¥{{ totalPayable }}</span></div>
      <el-button type="primary" :loading="submitting" @click="submit">提交订单</el-button>
    </div>

    <el-dialog v-model="addressDialog" title="新增收货地址" width="92%" style="max-width: 460px">
      <el-form :model="addrForm" label-position="top">
        <el-form-item label="收货人"><el-input v-model="addrForm.receiver" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="addrForm.phone" maxlength="11" /></el-form-item>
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
        <el-button type="primary" @click="createAddress">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type AddressItem, type CartItem, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface PreviewItem {
  skuId: number
  spuName: string
  skuName: string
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
}

const router = useRouter()
const loading = ref(false)
const submitting = ref(false)
const cartItems = ref<CartItem[]>([])
const groups = ref<PreviewGroup[]>([])
const addresses = ref<AddressItem[]>([])
const coupons = ref<CouponItem[]>([])
const selectedAddressId = ref<number | undefined>(undefined)
const couponSelection = reactive<Record<number, number | undefined>>({})
const addressDialog = ref(false)
const addrForm = reactive({ receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: false })

function couponsFor(g: PreviewGroup) {
  return coupons.value.filter((c) => {
    if (c.merchantId !== null && c.merchantId !== g.merchantId) {
      return false
    }
    return Number(c.thresholdAmount) <= Number(g.itemAmount)
  })
}

function couponLabel(c: CouponItem) {
  if (c.type === 'FIXED') {
    return `${c.name}（满${c.thresholdAmount}减${c.discountAmount}）`
  }
  return `${c.name}（${Number(c.discountRate) * 10}折）`
}

function couponDiscountFor(g: PreviewGroup): number {
  const couponId = couponSelection[g.merchantId]
  if (!couponId) {
    return 0
  }
  const c = coupons.value.find((x) => x.id === couponId)
  if (!c) {
    return 0
  }
  const itemAmount = Number(g.itemAmount)
  let discount = 0
  if (c.type === 'FIXED') {
    discount = Number(c.discountAmount ?? 0)
  } else {
    discount = Math.round(itemAmount * (1 - Number(c.discountRate)) * 100) / 100
    if (c.maxDiscountAmount) {
      discount = Math.min(discount, Number(c.maxDiscountAmount))
    }
  }
  return Math.max(0, discount)
}

function groupPayable(g: PreviewGroup): string {
  const itemAmount = Number(g.itemAmount)
  const promo = Number(g.promotionReduce)
  const maxDiscount = Math.max(0, itemAmount - 0.01)
  const totalDiscount = Math.min(promo + couponDiscountFor(g), maxDiscount)
  return (itemAmount - totalDiscount).toFixed(2)
}

const totalPayable = computed(() => groups.value.reduce((sum, g) => sum + Number(groupPayable(g)), 0).toFixed(2))

async function loadAddresses() {
  addresses.value = await http.get<AddressItem[]>('/user/addresses')
  const def = addresses.value.find((a) => a.isDefault) ?? addresses.value[0]
  selectedAddressId.value = def?.id
}

async function load() {
  loading.value = true
  try {
    const all = await http.get<CartItem[]>('/cart')
    cartItems.value = all.filter((i) => i.checked && i.spuStatus === 'ON_SALE' && i.skuStatus === 'ENABLE'
      && i.merchantStatus === 'APPROVED' && i.openStatus === 'OPEN' && i.availableStock >= i.quantity)
    if (!cartItems.value.length) {
      ElMessage.warning('没有可结算的商品')
      await router.replace('/cart')
      return
    }
    const preview = await http.post<PreviewResult>('/orders/preview', {
      items: cartItems.value.map((i) => ({ skuId: i.skuId, quantity: i.quantity }))
    })
    groups.value = preview.groups
    await loadAddresses()
    const mine = await http.get<PageResult<CouponItem>>('/user/coupons/mine', { params: { status: 'UNUSED', pageSize: 100 } })
    coupons.value = mine.list
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function createAddress() {
  try {
    await http.post('/user/addresses', { ...addrForm })
    addressDialog.value = false
    Object.assign(addrForm, { receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: false })
    await loadAddresses()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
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
    const data = await http.post<{ orderNos: string[] }>('/orders', {
      items: cartItems.value.map((i) => ({ skuId: i.skuId, quantity: i.quantity })),
      addressId: selectedAddressId.value,
      coupons: couponList
    })
    for (const item of cartItems.value) {
      try {
        await http.delete(`/cart/items/${item.id}`)
      } catch {
        // 清理购物车失败不阻塞下单结果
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
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 12px;
}

.section {
  margin-bottom: 12px;
}

.section-title {
  font-weight: 600;
  margin-bottom: 8px;
}

.address-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.address-item {
  border: 1px solid var(--color-border);
  border-radius: var(--radius);
  padding: 10px;
  cursor: pointer;
}

.address-item.active {
  border-color: var(--color-primary);
  background: #eff6ff;
}

.item-row,
.amount-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 4px 0;
  gap: 8px;
}

.item-name {
  flex: 1;
  min-width: 0;
}

.discount {
  color: var(--color-success);
}

.total-row {
  border-top: 1px solid var(--color-border);
  margin-top: 6px;
  padding-top: 8px;
  font-weight: 600;
}

.submit-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  position: sticky;
  bottom: 60px;
}

@media (min-width: 768px) {
  .submit-bar {
    bottom: 0;
  }
}

.region-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
</style>
