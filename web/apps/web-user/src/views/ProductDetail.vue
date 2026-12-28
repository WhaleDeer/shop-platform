<template>
  <div class="page detail-page" v-loading="loading">
    <template v-if="detail">
      <div class="crumb">
        <router-link to="/">首页</router-link>
        <AppIcon name="chev" />
        <router-link to="/search">全部商品</router-link>
        <template v-if="detail.categoryName">
          <AppIcon name="chev" />
          <span>{{ detail.categoryName }}</span>
        </template>
        <AppIcon name="chev" />
        <span>{{ detail.name }}</span>
      </div>

      <div class="detail-top">
        <div class="gallery">
          <div class="main-img">
            <img v-if="activeImage" :src="activeImage" :alt="detail.name">
            <span v-else class="img-fallback">{{ detail.name.slice(0, 4) }}</span>
            <span v-if="galleryImages.length > 1" class="img-hint">{{ activeImageIndex + 1 }} / {{ galleryImages.length }}</span>
            <span v-if="detail.seckill" class="img-seckill">限时秒杀</span>
          </div>
          <div v-if="galleryImages.length > 1" class="thumbs">
            <button
              v-for="(img, idx) in galleryImages"
              :key="`${img}-${idx}`"
              type="button"
              class="thumb"
              :class="{ active: idx === activeImageIndex }"
              @click="activeImageIndex = idx"
            >
              <img :src="img" :alt="`${detail.name} 图 ${idx + 1}`">
            </button>
          </div>
        </div>

        <div class="d-info">
          <h1>{{ detail.name }}</h1>
          <p v-if="detail.subtitle" class="d-sub">{{ detail.subtitle }}</p>

          <div class="d-pricebox">
            <div class="price-big-row">
              <span class="label">价格</span>
              <span class="price-big">{{ formatMoney(currentPrice) }}</span>
              <span v-if="isSeckillSku" class="price-promo">秒杀进行中</span>
              <span v-else-if="detail.maxPrice && detail.minPrice && detail.maxPrice !== detail.minPrice" class="price-promo">多规格可选</span>
            </div>
            <div v-if="detail.seckill" class="d-row">
              <span class="label">秒杀</span>
              <span>限时秒杀 · 剩余 {{ seckillRemaining }} 件 · 每人限购 {{ detail.seckill.perUserLimit }} 件</span>
            </div>
            <div v-else class="d-row">
              <span class="label">促销</span>
              <span>满减与优惠券在结算页自动计算最优优惠</span>
            </div>
            <div v-if="shopCoupons.length" class="d-row">
              <span class="label">优惠券</span>
              <span class="coupon-tags">
                <span v-for="c in shopCoupons.slice(0, 3)" :key="c.id" class="coupon-tag">{{ c.name }}</span>
              </span>
            </div>
            <div class="d-row">
              <span class="label">配送</span>
              <span><AppIcon name="loc" class="loc-ic" />商家发货 · {{ canBuy ? '现货' : (selectedSku ? '暂时缺货' : '暂不可售') }}</span>
            </div>
            <div class="d-row">
              <span class="label">服务</span>
              <span class="service-list">
                <span><AppIcon name="shield" />正品保障</span>
                <span><AppIcon name="check" />7天无理由退货</span>
                <span><AppIcon name="check" />极速退款</span>
              </span>
            </div>
          </div>

          <div v-if="detail.seckill" class="seckill-notice">
            本次秒杀仅【{{ seckillSku?.name ?? '指定' }}】规格参与，其余规格按日常价购买；每人限购 {{ detail.seckill.perUserLimit }} 件
          </div>

          <template v-if="specGroups.length">
            <div v-for="g in specGroups" :key="g.name" class="d-row sku-row">
              <span class="label">{{ g.name }}</span>
              <div class="sku-opts">
                <button
                  v-for="v in g.values"
                  :key="v"
                  type="button"
                  class="spec-option"
                  :class="{ active: selectedSpecs[g.name] === v, unavailable: !!specOptionReason(g.name, v) }"
                  :title="specOptionReason(g.name, v) || undefined"
                  :aria-label="specOptionAria(g.name, v)"
                  @click="selectSpec(g.name, v)"
                >
                  {{ v }}
                </button>
              </div>
            </div>
          </template>
          <div v-else-if="detail.skus.length" class="d-row sku-row">
            <span class="label">规格</span>
            <div class="sku-opts">
              <button type="button" class="spec-option active" aria-label="默认规格">{{ selectedSku?.name || '默认规格' }}</button>
            </div>
          </div>
          <div v-if="specReason" class="spec-reason">{{ specReason }}</div>
          <div class="d-row qty-row">
            <span class="label">数量</span>
            <QuantityStepper v-model="quantity" :min="1" :max="Math.max(1, selectedSku?.availableStock ?? 1)" />
            <span class="stock" :class="{ out: !canBuy }">{{ canBuy ? `库存 ${selectedSku?.availableStock ?? 0}` : (selectedSku ? '暂时缺货' : '暂不可售') }}</span>
          </div>

          <div class="d-actions">
            <button type="button" class="btn-cart" :disabled="!canBuy" @click="addToCart(false)">
              <AppIcon name="cart" />加入购物车
            </button>
            <button v-if="isSeckillSku" type="button" class="btn-buy" :disabled="!canBuy || seckillSoldOut" @click="openSeckill">{{ seckillSoldOut ? '已抢光' : '立即抢购' }}</button>
            <button v-else type="button" class="btn-buy" :disabled="!canBuy" @click="addToCart(true)">立即购买</button>
            <button
              type="button"
              class="btn-fav"
              :class="{ active: detail.favorite }"
              :title="detail.favorite ? '取消收藏' : '收藏'"
              :aria-label="detail.favorite ? '取消收藏' : '收藏'"
              @click="toggleFavorite"
            >
              <AppIcon name="heart" />
            </button>
          </div>
          <p class="d-tip">已选：{{ selectedSku?.name ?? '默认规格' }}，{{ quantity }} 件</p>

          <router-link :to="`/shop/${shopLink}`" class="shop-card">
            <div class="shop-logo">{{ (detail.shop?.shopName ?? detail.shopName ?? '店').slice(0, 1) }}</div>
            <div class="shop-meta">
              <strong>{{ detail.shop?.shopName ?? detail.shopName }}</strong>
              <p>{{ detail.shop?.notice || detail.shop?.description || '精选好店' }}</p>
            </div>
          </router-link>
        </div>
      </div>

      <div class="detail-tabs">
        <button type="button" :class="{ active: detailTab === 'desc' }" @click="detailTab = 'desc'">商品介绍</button>
        <button type="button" :class="{ active: detailTab === 'specs' }" @click="detailTab = 'specs'">规格参数</button>
        <button type="button" :class="{ active: detailTab === 'reviews' }" @click="detailTab = 'reviews'">商品评价 ({{ totalReviews }})</button>
        <button type="button" :class="{ active: detailTab === 'service' }" @click="detailTab = 'service'">售后保障</button>
      </div>

      <div class="detail-body">
        <template v-if="detailTab === 'desc'">
          <p class="desc-text">{{ detail.description || '暂无详情' }}</p>
        </template>

        <template v-else-if="detailTab === 'specs'">
          <div v-if="specRows.length" class="spec-table">
            <template v-for="r in specRows" :key="r.label + r.value">
              <div>{{ r.label }}</div>
              <div>{{ r.value }}</div>
            </template>
          </div>
          <el-empty v-else description="暂无规格参数" :image-size="60" />
        </template>

        <template v-else-if="detailTab === 'reviews'">
          <div class="review-summary">
            <span>评分 <strong>{{ Number(detail.reviewSummary?.avgRating ?? 0).toFixed(1) }}</strong></span>
            <span>共 <strong>{{ totalReviews }}</strong> 条评价</span>
          </div>
          <div v-for="r in reviews" :key="r.id" class="rv">
            <div class="rv-avatar">{{ r.nickname.slice(0, 1) }}</div>
            <div class="rv-body">
              <div class="rv-head">
                <span>{{ r.nickname }}</span>
                <span class="stars">{{ '★'.repeat(r.rating) }}{{ '☆'.repeat(5 - r.rating) }}</span>
                <span>{{ formatTime(r.createdAt) }}</span>
              </div>
              <p>{{ r.content }}</p>
              <div v-if="r.replyContent" class="reply">商家回复：{{ r.replyContent }}</div>
            </div>
          </div>
          <el-empty v-if="!reviews.length" description="暂无评价" :image-size="60" />
          <div v-if="totalReviews > reviews.length" class="more">
            <el-button link type="primary" @click="loadReviews(reviewPage + 1)">加载更多评价</el-button>
          </div>
        </template>

        <template v-else>
          <div class="service-doc">
            <p>正品保障：平台对入驻商家进行审核，商品由对应商家发货。</p>
            <p>7 天无理由退货：符合条件的商品可在订单内申请退货退款，同意后填写退货物流，商家确认收货后入库并退款。</p>
            <p>极速退款：仅退款、未发货订单等场景支持快速退款处理。</p>
          </div>
        </template>
      </div>

      <div class="m-buybar">
        <div class="m-buy-icons">
          <button type="button" :class="{ active: detail.favorite }" @click="toggleFavorite">
            <AppIcon name="heart" /><span>{{ detail.favorite ? '已收藏' : '收藏' }}</span>
          </button>
          <router-link to="/cart">
            <AppIcon name="cart" /><span>购物车</span>
          </router-link>
        </div>
        <div class="m-buy-btns">
          <button type="button" class="m-btn cart" :disabled="!canBuy" @click="addToCart(false)">加入购物车</button>
          <button v-if="isSeckillSku" type="button" class="m-btn buy" :disabled="!canBuy || seckillSoldOut" @click="openSeckill">{{ seckillSoldOut ? '已抢光' : '立即抢购' }}</button>
          <button v-else type="button" class="m-btn buy" :disabled="!canBuy" @click="addToCart(true)">立即购买</button>
        </div>
      </div>

      <AddressFormDialog v-model="addressDialog" @created="onSeckillAddressCreated" />
      <el-dialog v-model="seckillVisible" title="秒杀抢购" width="92%" style="max-width: 420px">
        <div class="muted">秒杀价 ¥{{ detail.seckill?.seckillPrice }}，每人限购 {{ detail.seckill?.perUserLimit }} 件</div>
        <el-form label-position="top" style="margin-top: 12px">
          <el-form-item label="规格">
            <div class="seckill-spec">{{ seckillSku?.name ?? '秒杀规格' }}</div>
            <div class="muted seckill-limit">仅该规格参与秒杀，每人限购 {{ detail.seckill?.perUserLimit }} 件，剩余 {{ seckillRemaining }} 件</div>
          </el-form-item>
          <el-form-item label="数量">
            <el-input-number v-model="seckillQty" :min="1" :max="seckillMaxQty" />
          </el-form-item>
          <el-form-item label="收货地址">
            <el-select v-model="seckillAddressId" placeholder="选择收货地址" style="width: 100%">
              <el-option
                v-for="a in addresses"
                :key="a.id"
                :label="`${a.receiver} ${a.phone} ${a.province}${a.city}${a.district}${a.detail}`"
                :value="a.id"
              />
            </el-select>
            <el-button link type="primary" size="small" style="margin-top: 4px; padding: 0" @click="addressDialog = true">
              + 新增收货地址
            </el-button>
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="seckillVisible = false">取消</el-button>
          <el-button type="danger" :loading="seckillLoading" :disabled="seckillSoldOut" @click="submitSeckill">确认抢购</el-button>
        </template>
      </el-dialog>
    </template>
    <el-empty v-else-if="!loading && loadError" description="商品不存在或已下架">
      <el-button type="primary" @click="router.push('/')">返回首页</el-button>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, formatMoney, formatTime, type AddressItem, type PageResult, type SkuItem, type SpuItem, type SpecDefItem } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { useCartStore } from '@/stores/cart'
import AppIcon from '@/components/AppIcon.vue'
import QuantityStepper from '@/components/QuantityStepper.vue'
import AddressFormDialog from '@/components/AddressFormDialog.vue'

interface SeckillInfo {
  id: number
  skuId: number
  seckillPrice: string
  seckillStock: number
  soldCount: number
  perUserLimit: number
  startTime: string
  endTime: string
}

interface ShopInfo {
  id?: number
  shopName: string
  logoUrl: string | null
  description: string | null
  notice: string | null
}

interface ProductDetail extends SpuItem {
  shop: ShopInfo
  skus: SkuItem[]
  seckill: SeckillInfo | null
  reviewSummary: { avgRating: number | string; count: number }
  favorite: boolean
}

interface ReviewItem {
  id: number
  rating: number
  content: string
  nickname: string
  replyContent: string | null
  createdAt: string
}

interface ClaimableCoupon {
  id: number
  name: string
  merchantId: number | null
  thresholdAmount: string
}

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const cart = useCartStore()
const detail = ref<ProductDetail | null>(null)
const loading = ref(false)
const loadError = ref(false)
const selectedSpecs = ref<Record<string, string>>({})
const quantity = ref(1)
const reviews = ref<ReviewItem[]>([])
const totalReviews = ref(0)
const reviewPage = ref(1)
const seckillVisible = ref(false)
const seckillQty = ref(1)
const seckillAddressId = ref<number | undefined>(undefined)
const seckillLoading = ref(false)
const favoriteBusy = ref(false)
const addressDialog = ref(false)
const addresses = ref<AddressItem[]>([])
const coupons = ref<ClaimableCoupon[]>([])
const activeImageIndex = ref(0)
const detailTab = ref<'desc' | 'specs' | 'reviews' | 'service'>('desc')

function buildSpecGroups(d: ProductDetail): SpecDefItem[] {
  const defs = Array.isArray(d.specDef)
    ? d.specDef.filter((item): item is SpecDefItem => !!item && typeof item === 'object'
      && typeof (item as SpecDefItem).name === 'string' && Array.isArray((item as SpecDefItem).values))
    : []
  if (defs.length) {
    return defs.map((item) => ({ name: item.name, values: item.values.map(String) }))
  }
  const map = new Map<string, string[]>()
  for (const sku of d.skus ?? []) {
    Object.entries(sku.specs ?? {}).forEach(([name, value]) => {
      if (!map.has(name)) {
        map.set(name, [])
      }
      const values = map.get(name) as string[]
      const text = String(value)
      if (!values.includes(text)) {
        values.push(text)
      }
    })
  }
  return [...map.entries()].map(([name, values]) => ({ name, values }))
}

const specGroups = computed<SpecDefItem[]>(() => (detail.value ? buildSpecGroups(detail.value) : []))

function skuForSpecs(specs: Record<string, string>) {
  const d = detail.value
  if (!d?.skus?.length) {
    return undefined
  }
  if (!specGroups.value.length) {
    return d.skus[0]
  }
  return d.skus.find((sku) => specGroups.value.every((g) => String(sku.specs?.[g.name] ?? '') === (specs[g.name] ?? '')))
}

const selectedSku = computed(() => skuForSpecs(selectedSpecs.value))
const canBuy = computed(() => !!selectedSku.value && (selectedSku.value.availableStock ?? 0) > 0)
const specReason = computed(() => {
  if (!detail.value?.skus?.length) {
    return ''
  }
  if (!selectedSku.value) {
    return '当前规格组合暂不可售'
  }
  if ((selectedSku.value.availableStock ?? 0) <= 0) {
    return '当前规格组合暂时缺货'
  }
  return ''
})
const seckillRemaining = computed(() => {
  const s = detail.value?.seckill
  return s ? Math.max(0, s.seckillStock - s.soldCount) : 0
})
const isSeckillSku = computed(() => !!detail.value?.seckill && selectedSku.value?.id === detail.value.seckill.skuId)
const seckillSku = computed(() => detail.value?.skus.find((s) => s.id === detail.value?.seckill?.skuId))
const seckillSoldOut = computed(() => !!detail.value?.seckill && seckillRemaining.value <= 0)
const seckillMaxQty = computed(() => Math.max(1, Math.min(
  detail.value?.seckill?.perUserLimit ?? 1,
  seckillRemaining.value,
  selectedSku.value?.availableStock ?? 0
)))

watch(selectedSku, (sku) => {
  const max = Math.max(1, sku?.availableStock ?? 1)
  if (quantity.value > max) {
    quantity.value = max
  }
})

const currentPrice = computed(() => {
  if (detail.value?.seckill && isSeckillSku.value) {
    return detail.value.seckill.seckillPrice
  }
  return selectedSku.value?.price ?? detail.value?.minPrice
})

function specOptionReason(groupName: string, value: string) {
  if (!detail.value || !specGroups.value.length) {
    return ''
  }
  const sku = skuForSpecs({ ...selectedSpecs.value, [groupName]: value })
  if (!sku) {
    return '该规格组合暂不可售'
  }
  if ((sku.availableStock ?? 0) <= 0) {
    return '该规格组合暂无库存'
  }
  return ''
}

function specOptionAria(groupName: string, value: string) {
  const reason = specOptionReason(groupName, value)
  return reason ? `${groupName} ${value}（${reason}）` : `${groupName} ${value}`
}

function selectSpec(groupName: string, value: string) {
  selectedSpecs.value = { ...selectedSpecs.value, [groupName]: value }
}

function initSelection(d: ProductDetail) {
  const groups = buildSpecGroups(d)
  const skus = d.skus ?? []
  const seckillMatch = d.seckill ? skus.find((s) => s.id === d.seckill?.skuId) : undefined
  const chosen = seckillMatch ?? skus.find((s) => (s.availableStock ?? 0) > 0) ?? skus[0]
  const map: Record<string, string> = {}
  for (const g of groups) {
    const value = chosen?.specs?.[g.name]
    map[g.name] = value && g.values.includes(String(value)) ? String(value) : (g.values[0] ?? '')
  }
  selectedSpecs.value = map
}
const galleryImages = computed(() => {
  const d = detail.value
  if (!d) {
    return []
  }
  const list = (d.images ?? []).filter((x): x is string => typeof x === 'string' && x.length > 0)
  if (d.mainImage && !list.includes(d.mainImage)) {
    list.unshift(d.mainImage)
  }
  return list
})
const activeImage = computed(() => galleryImages.value[activeImageIndex.value] ?? detail.value?.mainImage ?? '')
const shopLink = computed(() => detail.value?.shop?.id ?? detail.value?.merchantId ?? 0)
const shopCoupons = computed(() => coupons.value.filter((c) => {
  if (c.merchantId === null) {
    return true
  }
  return c.merchantId === detail.value?.merchantId || c.merchantId === detail.value?.shop?.id
}))
const specRows = computed<{ label: string; value: string }[]>(() => {
  const rows: { label: string; value: string }[] = []
  const attrs = detail.value?.attrs
  if (attrs && typeof attrs === 'object') {
    Object.entries(attrs).forEach(([k, v]) => {
      if (v !== null && v !== undefined && typeof v !== 'object') {
        rows.push({ label: k, value: String(v) })
      }
    })
  }
  const sku = selectedSku.value
  if (sku?.specs) {
    Object.entries(sku.specs).forEach(([k, v]) => {
      if (!rows.some((r) => r.label === k)) {
        rows.push({ label: k, value: String(v) })
      }
    })
  }
  const shopName = detail.value?.shop?.shopName ?? detail.value?.shopName
  if (shopName) {
    rows.push({ label: '店铺', value: shopName })
  }
  return rows
})

function requireLogin() {
  if (!auth.isLogin) {
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return false
  }
  return true
}

async function loadDetail() {
  loading.value = true
  try {
    const data = await http.get<ProductDetail>(`/catalog/spus/${route.params.id}`)
    detail.value = data
    activeImageIndex.value = 0
    detailTab.value = 'desc'
    reviews.value = []
    totalReviews.value = 0
    reviewPage.value = 1
    quantity.value = 1
    initSelection(data)
    loadError.value = false
    await loadReviews(1)
  } catch (e) {
    loadError.value = true
    detail.value = null
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
  try {
    coupons.value = await http.get<ClaimableCoupon[]>('/coupons/claimable')
  } catch {
    coupons.value = []
  }
}

async function loadReviews(page: number) {
  try {
    const data = await http.get<PageResult<ReviewItem>>(`/catalog/spus/${route.params.id}/reviews`, { params: { page, pageSize: 5 } })
    reviewPage.value = page
    totalReviews.value = data.total
    reviews.value = page === 1 ? data.list : [...reviews.value, ...data.list]
  } catch {
    // 评价加载失败不阻塞详情
  }
}

async function addToCart(buyNow: boolean) {
  if (!requireLogin()) {
    return
  }
  const sku = selectedSku.value
  if (!sku?.id) {
    return
  }
  if (!canBuy.value) {
    ElMessage.warning(specReason.value || '当前规格暂不可购买')
    return
  }
  if (buyNow) {
    await router.push({
      path: '/checkout',
      query: { skuId: String(sku.id), quantity: String(quantity.value) },
    })
    return
  }
  try {
    await http.post('/cart/items', { skuId: sku.id, quantity: quantity.value })
    if (detail.value?.seckill && sku.id === detail.value.seckill.skuId) {
      ElMessage.success('购物车按日常价结算，秒杀请点击立即抢购')
    } else {
      ElMessage.success('已加入购物车')
    }
    await cart.load(true)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function toggleFavorite() {
  if (!requireLogin() || !detail.value || favoriteBusy.value) {
    return
  }
  const target = !detail.value.favorite
  favoriteBusy.value = true
  detail.value.favorite = target
  try {
    if (target) {
      await http.post(`/user/favorites/${detail.value.id}`)
      ElMessage.success('已收藏')
    } else {
      await http.delete(`/user/favorites/${detail.value.id}`)
      ElMessage.success('已取消收藏')
    }
  } catch (e) {
    if (detail.value) {
      detail.value.favorite = !target
    }
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  } finally {
    favoriteBusy.value = false
  }
}

async function openSeckill() {
  if (!requireLogin() || !detail.value?.seckill) {
    return
  }
  if (!isSeckillSku.value) {
    ElMessage.warning('请选择参与秒杀的规格')
    return
  }
  if (!canBuy.value) {
    ElMessage.warning(specReason.value || '当前规格暂时缺货')
    return
  }
  if (seckillSoldOut.value) {
    ElMessage.warning('秒杀商品已抢光')
    return
  }
  try {
    await loadSeckillAddresses()
    const requested = quantity.value
    const limit = seckillMaxQty.value
    const finalQty = Math.max(1, Math.min(requested, limit))
    if (finalQty !== requested) {
      ElMessage.info(`已按秒杀限购/库存调整为 ${finalQty} 件`)
    }
    seckillQty.value = finalQty
    seckillVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载地址失败')
  }
}

async function loadSeckillAddresses(preferId?: number) {
  addresses.value = await http.get<AddressItem[]>('/user/addresses')
  const preferred = preferId ? addresses.value.find((a) => a.id === preferId) : undefined
  const def = preferred ?? addresses.value.find((a) => a.isDefault) ?? addresses.value[0]
  seckillAddressId.value = def?.id
}

async function onSeckillAddressCreated(created: AddressItem) {
  try {
    await loadSeckillAddresses(created.id)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '地址列表刷新失败')
  }
}

async function submitSeckill() {
  if (!detail.value?.seckill || !seckillAddressId.value) {
    ElMessage.warning('请选择收货地址')
    return
  }
  if (seckillSoldOut.value) {
    ElMessage.warning('秒杀商品已抢光')
    return
  }
  seckillQty.value = Math.max(1, Math.min(seckillQty.value, seckillMaxQty.value))
  seckillLoading.value = true
  try {
    const data = await http.post<{ orderNo: string }>('/orders/seckill', {
      activityId: detail.value.seckill.id,
      quantity: seckillQty.value,
      addressId: seckillAddressId.value,
    })
    seckillVisible.value = false
    ElMessage.success('抢购成功，请尽快支付')
    await router.push(`/pay/${data.orderNo}`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '抢购失败')
  } finally {
    seckillLoading.value = false
  }
}

watch(() => route.params.id, (id, oldId) => {
  if (id && id !== oldId) {
    detail.value = null
    selectedSpecs.value = {}
    loadDetail()
  }
})

onMounted(loadDetail)
</script>

<style scoped>
.detail-top {
  display: flex;
  align-items: flex-start;
  gap: 18px;
  margin-top: 2px;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.gallery {
  width: 380px;
  flex-shrink: 0;
}

.main-img {
  position: relative;
  aspect-ratio: 1 / 1;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  overflow: hidden;
  background: var(--surface-subtle);
}

.main-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.img-fallback {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-4);
  font-size: 20px;
}

.img-hint {
  position: absolute;
  right: 8px;
  bottom: 8px;
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background: rgba(0, 0, 0, 0.42);
  color: var(--surface);
  font-size: 11px;
}

.img-seckill {
  position: absolute;
  left: 0;
  top: 0;
  padding: 3px 9px;
  border-radius: 0 0 6px 0;
  background: var(--brand);
  color: var(--surface);
  font-size: 11px;
  font-weight: 600;
}

.thumbs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.thumb {
  width: 56px;
  height: 56px;
  padding: 0;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  overflow: hidden;
  background: var(--surface-subtle);
  cursor: pointer;
}

.thumb.active {
  border-color: var(--brand);
  box-shadow: 0 0 0 1px var(--brand);
}

.thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.d-info {
  flex: 1;
  min-width: 0;
}

.d-info h1 {
  margin: 0 0 4px;
  font-size: 22px;
  line-height: 1.35;
  font-weight: 700;
}

.d-sub {
  margin: 0 0 10px;
  font-size: var(--font-sm);
  color: var(--brand);
}

.d-pricebox {
  margin-bottom: 10px;
  padding: 10px 12px;
  border-radius: 4px;
  background: var(--brand-soft);
}

.price-big-row {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 5px;
}

.price-big-row .label {
  width: 42px;
  flex-shrink: 0;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.price-big {
  font-size: 30px;
  font-weight: 800;
  line-height: 1.1;
  letter-spacing: -0.5px;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}

.price-promo {
  padding: 2px 7px;
  border-radius: var(--radius-sm);
  background: var(--gold-light);
  color: var(--gold);
  font-size: 11.5px;
  white-space: nowrap;
}

.d-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 3px 0;
  font-size: var(--font-sm);
  line-height: 1.6;
  color: var(--text-2);
}

.d-row .label {
  width: 42px;
  flex-shrink: 0;
  padding-top: 1px;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.coupon-tags {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 5px;
}

.coupon-tag {
  display: inline-flex;
  align-items: center;
  padding: 1px 6px;
  border: 1px solid rgba(225, 37, 27, 0.35);
  border-radius: var(--radius-sm);
  background: var(--surface);
  color: var(--brand);
  font-size: 11px;
  line-height: 1.5;
  white-space: nowrap;
}

.loc-ic {
  color: var(--brand);
}

.service-list {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 12px;
}

.service-list span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  white-space: nowrap;
}

.service-list .app-icon {
  color: var(--brand);
  font-size: var(--font-sm);
}

.sku-row,
.qty-row {
  align-items: center;
}

.sku-row {
  margin-top: 7px;
}

.seckill-notice {
  margin: 0 0 8px;
  padding: 7px 10px;
  border: 1px solid rgba(225, 37, 27, 0.22);
  border-radius: var(--radius-sm);
  background: var(--brand-soft);
  color: var(--brand-dark);
  font-size: var(--font-xs);
  line-height: 1.55;
}

.sku-opts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.spec-option {
  position: relative;
  padding: 6px 14px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  background: var(--surface);
  color: var(--color-text);
  font-size: 12.5px;
  line-height: 1.4;
  cursor: pointer;
}

.spec-option:hover {
  border-color: var(--brand);
  color: var(--brand);
}

.spec-option.active {
  border-color: var(--brand);
  background: var(--brand-soft);
  color: var(--brand);
}

.spec-option.active::after {
  content: "";
  position: absolute;
  right: 0;
  bottom: 0;
  border: 6px solid transparent;
  border-right-color: var(--brand);
  border-bottom-color: var(--brand);
}

.spec-option.unavailable {
  background: var(--surface-subtle);
  color: var(--text-4);
  border-style: dashed;
}

.spec-option.unavailable.active {
  border-color: var(--text-4);
  background: var(--surface-subtle);
  color: var(--text-2);
}

.spec-option.unavailable.active::after {
  border-right-color: var(--text-4);
  border-bottom-color: var(--text-4);
}

.spec-reason {
  margin: -2px 0 6px 50px;
  font-size: var(--font-xs);
  color: var(--color-warning);
}

.seckill-spec {
  font-weight: 600;
  color: var(--color-text);
}

.seckill-limit {
  margin-top: 3px;
  font-size: var(--font-xs);
}

.stock {
  font-size: var(--font-xs);
  color: var(--color-success);
}

.stock.out {
  color: var(--color-muted);
}

.d-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 14px;
}

.btn-cart,
.btn-buy {
  height: 42px;
  padding: 0 30px;
  border: 0;
  border-radius: var(--radius-sm);
  color: var(--surface);
  font-size: 15px;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  white-space: nowrap;
  cursor: pointer;
}

.btn-cart {
  background: var(--promo);
}

.btn-buy {
  background: var(--brand);
}

.btn-cart:hover:not(:disabled),
.btn-buy:hover:not(:disabled) {
  filter: brightness(0.95);
}

.btn-cart:disabled,
.btn-buy:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.btn-fav {
  width: 42px;
  height: 42px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  background: var(--surface);
  color: var(--text-2);
  font-size: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.btn-fav:hover,
.btn-fav.active {
  border-color: var(--brand);
  color: var(--brand);
}

.d-tip {
  margin: 8px 0 0;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.shop-card {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-top: 14px;
  padding: 9px 11px;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  transition: border-color 0.18s, background 0.18s;
}

.shop-card:hover {
  border-color: rgba(225, 37, 27, 0.3);
  background: var(--brand-soft);
}

.shop-logo {
  width: 38px;
  height: 38px;
  flex-shrink: 0;
  border: 1px solid rgba(225, 37, 27, 0.25);
  border-radius: 50%;
  background: var(--brand-light);
  color: var(--brand);
  font-size: var(--font-md);
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.shop-meta {
  min-width: 0;
}

.shop-meta strong {
  display: block;
  font-size: var(--font-sm);
}

.shop-meta p {
  margin: 2px 0 0;
  font-size: 11.5px;
  color: var(--color-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.detail-tabs {
  display: flex;
  margin-top: 12px;
  padding: 0 8px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  overflow-x: auto;
}

.detail-tabs button {
  position: relative;
  height: 42px;
  padding: 0 20px;
  border: 0;
  background: transparent;
  color: var(--text-2);
  font-size: var(--font-sm);
  white-space: nowrap;
  cursor: pointer;
}

.detail-tabs button.active {
  color: var(--brand);
  font-weight: 700;
}

.detail-tabs button.active::after {
  content: "";
  position: absolute;
  left: 16px;
  right: 16px;
  bottom: 0;
  height: 2px;
  border-radius: 2px;
  background: var(--brand);
}

.detail-body {
  margin-top: 10px;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.desc-text {
  margin: 0;
  font-size: var(--font-sm);
  line-height: 1.85;
  color: var(--text-2);
  white-space: pre-wrap;
}

.spec-table {
  display: grid;
  grid-template-columns: 120px 1fr;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  overflow: hidden;
  font-size: 12.5px;
}

.spec-table div {
  padding: 8px 10px;
  border-bottom: 1px solid var(--color-border);
}

.spec-table div:nth-child(odd) {
  background: var(--surface-subtle);
  color: var(--color-muted);
}

.spec-table div:nth-last-child(-n + 2) {
  border-bottom: 0;
}

.review-summary {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 18px;
  margin-bottom: 8px;
  padding: 9px 12px;
  border-radius: 4px;
  background: var(--surface-subtle);
  font-size: var(--font-xs);
  color: var(--text-2);
}

.review-summary strong {
  font-size: var(--font-xl);
  color: var(--brand);
  margin-right: 2px;
}

.rv {
  display: flex;
  gap: 9px;
  padding: 10px 0;
  border-bottom: 1px dashed var(--color-border);
  font-size: 12.5px;
}

.rv:last-of-type {
  border-bottom: 0;
}

.rv-avatar {
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  border-radius: 50%;
  background: var(--brand-light);
  color: var(--brand);
  font-size: var(--font-xs);
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.rv-body {
  flex: 1;
  min-width: 0;
}

.rv-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: var(--font-xs);
  color: var(--text-3);
}

.stars {
  color: var(--promo);
  font-size: var(--font-xs);
  letter-spacing: 1px;
}

.rv p {
  margin: 4px 0 0;
  line-height: 1.6;
}

.reply {
  margin-top: 4px;
  padding: 5px 8px;
  border-radius: 4px;
  background: var(--surface-subtle);
  color: var(--text-2);
  font-size: var(--font-xs);
}

.more {
  margin-top: 8px;
  text-align: center;
}

.service-doc p {
  margin: 0 0 8px;
  font-size: var(--font-sm);
  line-height: 1.8;
  color: var(--text-2);
}

.service-doc p:last-child {
  margin-bottom: 0;
}

.m-buybar {
  display: none;
}

@media (max-width: 767px) {
  .detail-page {
    padding-bottom: 74px;
  }

  .detail-top {
    flex-direction: column;
    gap: 8px;
    padding: 0;
    border: 0;
    background: transparent;
  }

  .gallery {
    width: 100%;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    overflow: hidden;
    background: var(--surface);
  }

  .main-img {
    border: 0;
    border-radius: 0;
  }

  .thumbs {
    display: none;
  }

  .d-info {
    width: 100%;
    padding: 11px 12px;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    background: var(--surface);
  }

  .d-info h1 {
    font-size: 16.5px;
    line-height: 1.4;
  }

  .d-sub {
    margin-bottom: 8px;
    font-size: 11.5px;
  }

  .d-pricebox {
    margin-bottom: 8px;
    padding: 8px 9px;
  }

  .price-big {
    font-size: 25px;
  }

  .price-big-row .label,
  .d-row .label {
    width: 34px;
    font-size: 11px;
  }

  .d-row {
    gap: 6px;
    font-size: var(--font-xs);
  }

  .d-actions {
    display: none;
  }

  .d-tip {
    font-size: 11px;
  }

  .detail-tabs {
    margin-top: 8px;
    padding: 0 2px;
  }

  .detail-tabs button {
    height: 38px;
    padding: 0 11px;
    font-size: var(--font-xs);
  }

  .detail-tabs button.active::after {
    left: 8px;
    right: 8px;
  }

  .detail-body {
    margin-top: 8px;
    padding: 11px;
  }

  .spec-table {
    grid-template-columns: 84px 1fr;
    font-size: 11.5px;
  }

  .spec-table div {
    padding: 7px 8px;
  }

  .desc-text {
    font-size: var(--font-xs);
  }

  .m-buybar {
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    z-index: 50;
    display: flex;
    align-items: center;
    gap: 6px;
    padding: 6px 10px 8px;
    border-top: 1px solid var(--color-border);
    background: var(--surface);
  }

  .m-buy-icons {
    display: flex;
    gap: 12px;
    flex-shrink: 0;
    padding: 0 2px;
  }

  .m-buy-icons button,
  .m-buy-icons a {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 2px;
    border: 0;
    padding: 0;
    background: transparent;
    color: var(--text-2);
    font-size: 10px;
    cursor: pointer;
  }

  .m-buy-icons button.active {
    color: var(--brand);
  }

  .m-buy-icons .app-icon {
    font-size: 19px;
  }

  .m-buy-btns {
    flex: 1;
    min-width: 0;
    display: flex;
    gap: 6px;
  }

  .m-btn {
    flex: 1;
    height: 37px;
    border: 0;
    border-radius: var(--radius-pill);
    color: var(--surface);
    font-size: var(--font-sm);
    font-weight: 600;
    white-space: nowrap;
    cursor: pointer;
  }

  .m-btn.cart {
    background: var(--promo);
  }

  .m-btn.buy {
    background: var(--brand);
  }

  .m-btn:disabled {
    opacity: 0.5;
    cursor: not-allowed;
  }
}
</style>
