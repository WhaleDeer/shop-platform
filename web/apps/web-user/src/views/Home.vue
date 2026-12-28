<template>
  <div class="page home-page">
    <div class="home-hero">
      <aside class="cat-panel">
        <div v-for="c in categories" :key="c.id" class="cat-item">
          <router-link :to="`/category/${c.id}`" class="cat-parent">
            {{ c.name }}<AppIcon name="chev" />
          </router-link>
          <div v-if="(c.children ?? []).length" class="cat-children">
            <router-link v-for="ch in c.children" :key="ch.id" :to="`/category/${ch.id}`">{{ ch.name }}</router-link>
          </div>
        </div>
        <el-empty v-if="!categories.length && !loading" description="暂无分类" :image-size="60" />
      </aside>

      <div class="banner">
        <span class="banner-tag">鲸鹿好物 · 限时特惠</span>
        <h2>满减叠加<span>领券再省</span></h2>
        <p>数码 / 服饰 / 食品 / 家电 多店精选<br>限时秒杀与满减优惠券同步进行</p>
        <router-link to="/coupon-center" class="banner-btn">立即抢购</router-link>
        <div class="banner-deco"></div>
      </div>

      <aside class="home-side">
        <div class="user-box">
          <div class="user-row">
            <div class="avatar">{{ (auth.profile?.nickname || auth.profile?.loginName || '鲸').slice(0, 1) }}</div>
            <div>
              <strong>{{ auth.isLogin ? `Hi，${auth.profile?.nickname || auth.profile?.loginName}` : 'Hi，欢迎逛鲸鹿' }}</strong>
              <p>{{ auth.isLogin ? '查看订单与优惠券' : '登录后查看订单与优惠券' }}</p>
            </div>
          </div>
          <router-link v-if="!auth.isLogin" class="user-login" to="/login">登录 / 注册</router-link>
          <router-link v-else class="user-login" to="/profile">个人中心</router-link>
        </div>
        <div class="side-links">
          <router-link to="/orders"><AppIcon name="list" />我的订单</router-link>
          <router-link to="/coupon-center"><AppIcon name="ticket" />领券中心</router-link>
          <router-link to="/cart"><AppIcon name="cart" />购物车</router-link>
          <router-link to="/merchant-apply"><AppIcon name="shop" />商家入驻</router-link>
        </div>
        <div class="notice">
          <span class="tag tag-red">公告</span>
          <span>正品保障 · 7天无理由 · 极速退款</span>
        </div>
      </aside>
    </div>

    <div class="m-quick">
      <router-link to="/coupon-center"><span class="qi"><AppIcon name="ticket" /></span>领券中心</router-link>
      <button type="button" @click="scrollSeckill"><span class="qi"><AppIcon name="clock" /></span>限时秒杀</button>
      <router-link to="/category"><span class="qi"><AppIcon name="tag" /></span>全部分类</router-link>
      <router-link to="/orders"><span class="qi"><AppIcon name="list" /></span>我的订单</router-link>
      <router-link to="/cart"><span class="qi"><AppIcon name="cart" /></span>购物车</router-link>
      <router-link to="/favorites"><span class="qi"><AppIcon name="heart" /></span>我的收藏</router-link>
      <router-link to="/merchant-apply"><span class="qi"><AppIcon name="shop" /></span>商家入驻</router-link>
      <router-link to="/profile"><span class="qi"><AppIcon name="user" /></span>个人中心</router-link>
    </div>

    <section v-if="seckills.length" id="seckill" class="seckill">
      <div class="sec-head">
        <h3>限时秒杀</h3>
        <span v-if="countdown" class="countdown">
          <span class="cd-label">距结束</span>
          <template v-if="countdown.days > 0"><b>{{ countdown.days }}</b><span class="cd-sep">天</span></template><b>{{ countdown.hours }}</b><span class="cd-sep">:</span><b>{{ countdown.minutes }}</b><span class="cd-sep">:</span><b>{{ countdown.seconds }}</b>
        </span>
      </div>
      <div class="sk-grid">
        <router-link v-for="s in seckills" :key="s.id" :to="`/product/${s.spuId}`" class="sk-card" :class="{ 'sold-out': s.soldOut }">
          <div class="sk-img">
            <img v-if="s.mainImage" :src="s.mainImage" :alt="s.spuName">
            <span v-else>{{ s.spuName.slice(0, 2) }}</span>
            <span v-if="s.soldOut" class="sk-soldout">已抢光</span>
          </div>
          <div class="sk-info">
            <div class="sk-name">{{ s.spuName }}</div>
            <div class="sk-price">
              <small>¥</small>{{ moneyNum(s.seckillPrice) }}<span class="sk-orig">{{ formatMoney(s.originalPrice) }}</span>
            </div>
            <div class="sk-bar"><i :style="{ width: `${seckillProgress(s)}%` }"></i></div>
            <div class="sk-meta">已抢 {{ s.soldCount }} / {{ s.seckillStock }} · {{ s.shopName }}</div>
          </div>
        </router-link>
      </div>
    </section>

    <section v-if="coupons.length" class="coupon-sec">
      <div class="sec-head">
        <h3>领券中心</h3>
        <router-link class="more" to="/coupon-center">更多优惠券<AppIcon name="chev" /></router-link>
      </div>
      <div class="coupon-grid">
        <div v-for="c in coupons.slice(0, 4)" :key="c.id" class="coupon">
          <div class="coupon-amt">
            <strong v-if="c.type === 'FIXED'"><small>¥</small>{{ couponFixedText(c) }}</strong>
            <strong v-else>{{ couponRateText(c) }}</strong>
            <span>满{{ couponThresholdText(c) }}可用</span>
          </div>
          <div class="coupon-info">
            <strong>{{ c.name }}</strong>
            <span>{{ c.shopName ?? '平台通用券' }}</span>
          </div>
          <button type="button" :disabled="c.claimedCount >= 1 || c.remaining <= 0" @click="claimCoupon(c)">{{ c.claimedCount >= 1 ? '已领取' : c.remaining > 0 ? '领取' : '已抢光' }}</button>
        </div>
      </div>
    </section>

    <div class="service-bar">
      <span><AppIcon name="shield" />正品保障</span>
      <span><AppIcon name="check" />7天无理由退货</span>
      <span><AppIcon name="check" />极速退款</span>
      <span><AppIcon name="shop" />精选好店</span>
    </div>

    <section class="feed">
      <div class="sec-head">
        <h3>为你推荐</h3>
        <router-link class="more" to="/search">查看更多<AppIcon name="chev" /></router-link>
      </div>
      <div v-if="loading && !products.length" class="product-grid">
        <ProductCardSkeleton v-for="i in 8" :key="i" />
      </div>
      <div v-else-if="products.length" class="product-grid">
        <ProductCard
          v-for="p in products"
          :key="p.id"
          :product="p"
          :seckill-price="seckillPriceFor(p.id)"
          :coupon-eligible="couponEligible(p)"
        />
      </div>
      <el-empty v-else-if="!loading" description="暂无商品" />
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, formatMoney, type CategoryNode, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import AppIcon from '@/components/AppIcon.vue'
import ProductCard from '@/components/ProductCard.vue'
import ProductCardSkeleton from '@/components/ProductCardSkeleton.vue'

interface SeckillItem {
  id: number
  spuId: number
  merchantId: number
  shopName: string
  spuName: string
  mainImage: string | null
  seckillPrice: string
  originalPrice: string
  soldCount: number
  seckillStock: number
  perUserLimit: number
  startTime: string
  endTime: string
  soldOut?: boolean
}

interface ClaimableCoupon {
  id: number
  name: string
  type: string
  thresholdAmount: string
  discountAmount: string | null
  discountRate: string | null
  merchantId: number | null
  shopName: string | null
  remaining: number
  claimedCount: number
}

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const categories = ref<CategoryNode[]>([])
const seckills = ref<SeckillItem[]>([])
const products = ref<SpuItem[]>([])
const coupons = ref<ClaimableCoupon[]>([])
const loading = ref(false)
const now = ref(Date.now())
let clock: number | null = null

const countdown = computed(() => {
  if (!seckills.value.length) {
    return null
  }
  const ends = seckills.value
    .map((s) => new Date(s.endTime).getTime())
    .filter((t) => !Number.isNaN(t))
  if (!ends.length) {
    return null
  }
  const total = Math.max(0, Math.floor((Math.min(...ends) - now.value) / 1000))
  const days = Math.floor(total / 86400)
  const hours = Math.floor((total % 86400) / 3600)
  return {
    days,
    hours: String(days > 0 ? hours : Math.floor(total / 3600)).padStart(2, '0'),
    minutes: String(Math.floor((total % 3600) / 60)).padStart(2, '0'),
    seconds: String(total % 60).padStart(2, '0'),
  }
})

function moneyNum(value: string | number | null | undefined) {
  return formatMoney(value).replace(/^¥/, '')
}

function couponThresholdText(c: ClaimableCoupon) {
  const n = Number(c.thresholdAmount ?? 0)
  return Number.isInteger(n) ? String(n) : n.toFixed(2)
}

function couponFixedText(c: ClaimableCoupon) {
  const n = Number(c.discountAmount ?? 0)
  return Number.isInteger(n) ? String(n) : n.toFixed(2)
}

function couponRateText(c: ClaimableCoupon) {
  const r = Number(c.discountRate ?? 0) * 10
  return `${Number.isInteger(r) ? r : r.toFixed(1)}折`
}

function seckillProgress(s: SeckillItem) {
  if (s.soldOut || s.soldCount >= s.seckillStock) {
    return 100
  }
  return Math.min(100, Math.round((s.soldCount / Math.max(1, s.seckillStock)) * 100))
}

function seckillPriceFor(spuId: number) {
  return seckills.value.find((s) => s.spuId === spuId)?.seckillPrice ?? null
}

function couponEligible(p: SpuItem) {
  const price = Number(p.minPrice ?? 0)
  return coupons.value.some((c) => {
    if (c.merchantId !== null && c.merchantId !== p.merchantId) {
      return false
    }
    return Number(c.thresholdAmount ?? 0) <= price
  })
}

function scrollSeckill() {
  document.getElementById('seckill')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

async function claimCoupon(c: ClaimableCoupon) {
  if (!auth.isLogin) {
    await router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  try {
    await http.post(`/user/coupons/${c.id}/claim`)
    ElMessage.success('领取成功')
    await loadCoupons()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '领取失败')
  }
}

async function load() {
  loading.value = true
  try {
    const [cats, sec, spus] = await Promise.all([
      http.get<CategoryNode[]>('/catalog/categories'),
      http.get<SeckillItem[]>('/seckills/active'),
      http.get<PageResult<SpuItem>>('/catalog/spus', { params: { pageSize: 12, sort: 'sales' } }),
    ])
    categories.value = cats
    seckills.value = sec
    products.value = spus.list
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
  await loadCoupons()
  if (route.query.focus === 'seckill') {
    await nextTick()
    scrollSeckill()
  }
}

watch(() => route.query.focus, async (focus) => {
  if (focus === 'seckill') {
    await nextTick()
    scrollSeckill()
  }
})

async function loadCoupons() {
  try {
    coupons.value = await http.get<ClaimableCoupon[]>('/coupons/claimable')
  } catch {
    // 优惠券加载失败不阻塞首页
  }
}

watch(() => auth.isLogin, loadCoupons)

onMounted(() => {
  clock = window.setInterval(() => {
    now.value = Date.now()
  }, 1000)
  load()
})

onUnmounted(() => {
  if (clock !== null) {
    window.clearInterval(clock)
  }
})
</script>

<style scoped>
.home-hero {
  display: grid;
  grid-template-columns: 200px minmax(0, 1fr) 230px;
  gap: 10px;
  margin-top: 2px;
}

.cat-panel {
  background: var(--surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  padding: 7px 0;
}

.cat-item {
  padding: 5px 12px;
}

.cat-parent {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: var(--font-sm);
  font-weight: 600;
}

.cat-parent .app-icon {
  font-size: 11px;
  color: var(--text-4);
}

.cat-children {
  display: flex;
  flex-wrap: wrap;
  gap: 3px 8px;
  margin-top: 3px;
}

.cat-children a {
  font-size: var(--font-xs);
  color: var(--text-3);
}

.cat-children a:hover,
.cat-parent:hover {
  color: var(--brand);
}

.banner {
  position: relative;
  min-height: 300px;
  padding: 32px 34px;
  border-radius: var(--radius-md);
  overflow: hidden;
  color: var(--surface);
  display: flex;
  flex-direction: column;
  justify-content: center;
  background: linear-gradient(120deg, var(--brand-dark) 0%, var(--brand) 45%, var(--promo) 100%);
}

.banner-tag {
  align-self: flex-start;
  display: inline-flex;
  margin-bottom: 12px;
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  background: rgba(255, 255, 255, 0.22);
  font-size: var(--font-xs);
}

.banner h2 {
  margin: 0 0 8px;
  font-size: 35px;
  line-height: 1.2;
  letter-spacing: 1px;
}

.banner h2 span {
  display: inline-block;
  vertical-align: middle;
  margin-left: 8px;
  padding: 2px 8px;
  border-radius: 4px;
  background: var(--gold-light);
  color: var(--gold);
  font-size: 18px;
  font-weight: 600;
  letter-spacing: 0;
}

.banner p {
  margin: 0 0 18px;
  font-size: var(--font-md);
  line-height: 1.6;
  color: rgba(255, 255, 255, 0.86);
}

.banner-btn {
  align-self: flex-start;
  padding: 8px 20px;
  border-radius: var(--radius-pill);
  background: var(--surface);
  color: var(--brand);
  font-size: var(--font-sm);
  font-weight: 700;
}

.banner-deco {
  position: absolute;
  right: -46px;
  bottom: -60px;
  width: 230px;
  height: 230px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.12);
  pointer-events: none;
}

.banner-deco::before {
  content: "";
  position: absolute;
  left: -114px;
  top: -50px;
  width: 130px;
  height: 130px;
  border: 18px solid rgba(255, 255, 255, 0.12);
  border-radius: 50%;
}

.home-side {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.user-box {
  display: flex;
  flex-direction: column;
  gap: 7px;
  padding: 11px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.user-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.avatar {
  width: 38px;
  height: 38px;
  flex-shrink: 0;
  border: 1px solid rgba(225, 37, 27, 0.25);
  border-radius: 50%;
  background: var(--brand-light);
  color: var(--brand);
  font-size: 15px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.user-box strong {
  font-size: var(--font-sm);
}

.user-box p {
  margin: 0;
  font-size: 11px;
  color: var(--color-muted);
}

.user-login {
  align-self: flex-start;
  padding: 3px 14px;
  border-radius: var(--radius-pill);
  background: var(--brand);
  color: var(--surface);
  font-size: var(--font-xs);
}

.side-links {
  flex: 1;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 1px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  overflow: hidden;
  background: var(--color-border);
}

.side-links a {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
  padding: 9px 2px;
  background: var(--surface);
  font-size: var(--font-xs);
  color: var(--text-2);
}

.side-links a:hover {
  color: var(--brand);
}

.side-links .app-icon {
  font-size: 19px;
  color: var(--brand);
}

.notice {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 7px 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  font-size: 11.5px;
  color: var(--text-2);
  white-space: nowrap;
  overflow: hidden;
}

.notice .tag {
  flex-shrink: 0;
}

.m-quick {
  display: none;
}

.m-quick a,
.m-quick button {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  border: 0;
  padding: 0;
  background: transparent;
  color: var(--text-2);
  font-size: 11.5px;
  cursor: pointer;
}

.m-quick .qi {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--brand-light);
  color: var(--brand);
  font-size: 20px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.seckill,
.coupon-sec {
  margin-top: 12px;
  padding: 10px 12px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.seckill .sec-head,
.coupon-sec .sec-head {
  margin: 2px 0 8px;
}

.countdown {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-xs);
  color: var(--countdown-sep);
  white-space: nowrap;
}

.countdown .cd-label {
  color: var(--text-3);
}

.countdown b {
  min-width: 20px;
  padding: 2px 5px;
  border-radius: 3px;
  background: var(--countdown-bg);
  color: var(--countdown-fg);
  font-size: var(--font-xs);
  font-weight: 700;
  line-height: 1.4;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.countdown .cd-sep {
  font-weight: 700;
  color: var(--countdown-sep);
}

.sk-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 10px;
}

.sk-card {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
  padding: 8px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  transition: box-shadow 0.18s, border-color 0.18s;
}

.sk-card:hover {
  border-color: rgba(225, 37, 27, 0.25);
  box-shadow: 0 4px 14px rgba(225, 37, 27, 0.1);
}

.sk-img {
  position: relative;
  width: 92px;
  height: 92px;
  flex-shrink: 0;
  border-radius: 4px;
  overflow: hidden;
  background: var(--surface-muted);
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-4);
  font-size: var(--font-xs);
}

.sk-soldout {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.48);
  color: var(--surface);
  font-size: var(--font-xs);
  font-weight: 700;
  letter-spacing: 1px;
}

.sk-card.sold-out .sk-price,
.sk-card.sold-out .sk-name {
  opacity: 0.6;
}

.sk-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.sk-info {
  flex: 1;
  min-width: 0;
}

.sk-name {
  height: 2.7em;
  font-size: 12.5px;
  line-height: 1.35;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.sk-price {
  margin-top: 4px;
  color: var(--brand);
  font-size: 17px;
  font-weight: 800;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.sk-price small {
  margin-right: 1px;
  font-size: 11px;
}

.sk-orig {
  margin-left: 3px;
  color: var(--color-muted);
  font-size: 11px;
  font-weight: 400;
  text-decoration: line-through;
}

.sk-bar {
  height: 5px;
  margin: 6px 0 4px;
  border-radius: 3px;
  overflow: hidden;
  background: rgba(225, 37, 27, 0.12);
}

.sk-bar i {
  display: block;
  height: 100%;
  border-radius: 3px;
  background: linear-gradient(90deg, var(--promo), var(--brand));
}

.sk-meta {
  font-size: 11px;
  color: var(--color-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.coupon-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}

.coupon {
  display: flex;
  align-items: stretch;
  min-height: 70px;
  border: 1px solid rgba(225, 37, 27, 0.18);
  border-radius: var(--radius-md);
  overflow: hidden;
  background: linear-gradient(90deg, var(--brand-soft), var(--surface));
}

.coupon-amt {
  width: 64px;
  flex-shrink: 0;
  padding: 4px;
  border-right: 1px dashed rgba(225, 37, 27, 0.25);
  background: var(--brand-light);
  color: var(--brand);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}

.coupon-amt strong {
  font-size: 21px;
  font-weight: 800;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.coupon-amt strong small {
  margin-right: 1px;
  font-size: 11px;
}

.coupon-amt span {
  margin-top: 3px;
  font-size: 10px;
  color: var(--gold);
  white-space: nowrap;
}

.coupon-info {
  flex: 1;
  min-width: 0;
  padding: 8px 6px 8px 8px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.coupon-info strong {
  font-size: 12.5px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.coupon-info span {
  margin-top: 2px;
  font-size: 11px;
  color: var(--color-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.coupon button {
  align-self: center;
  flex-shrink: 0;
  margin-right: 7px;
  padding: 4px 8px;
  border: 0;
  border-radius: var(--radius-pill);
  background: var(--brand);
  color: var(--surface);
  font-size: 11px;
  white-space: nowrap;
  cursor: pointer;
}

.coupon button:disabled {
  background: var(--text-4);
  cursor: not-allowed;
}

.service-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 24px;
  margin-top: 12px;
  padding: 9px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  font-size: var(--font-xs);
  color: var(--text-2);
}

.service-bar span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
}

.service-bar .app-icon {
  color: var(--brand);
}

.feed {
  margin-top: 2px;
}

@media (max-width: 767px) {
  .home-hero {
    display: block;
  }

  .cat-panel,
  .home-side {
    display: none;
  }

  .banner {
    min-height: 156px;
    padding: 20px 18px;
  }

  .banner h2 {
    margin-bottom: 5px;
    font-size: 24px;
  }

  .banner h2 span {
    margin-left: 4px;
    padding: 1px 6px;
    font-size: var(--font-xs);
  }

  .banner-tag {
    margin-bottom: 8px;
    padding: 2px 8px;
    font-size: 10.5px;
  }

  .banner p {
    margin-bottom: 10px;
    font-size: 11.5px;
  }

  .banner-btn {
    padding: 5px 14px;
    font-size: 11.5px;
  }

  .banner-deco {
    right: -34px;
    bottom: -40px;
    width: 130px;
    height: 130px;
  }

  .m-quick {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: 10px 4px;
    margin-top: 8px;
    padding: 12px 6px;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    background: var(--surface);
  }

  .seckill,
  .coupon-sec {
    margin-top: 8px;
    padding: 8px 9px 10px;
  }

  .sk-grid {
    display: flex;
    gap: 7px;
    overflow-x: auto;
    padding-bottom: 2px;
  }

  .sk-card {
    flex: 0 0 150px;
    width: 150px;
    flex-direction: column;
    align-items: stretch;
    gap: 5px;
    padding: 6px;
  }

  .sk-img {
    width: 100%;
    height: auto;
    aspect-ratio: 1 / 1;
  }

  .sk-name {
    height: 2.8em;
    font-size: 11.5px;
  }

  .sk-price {
    margin-top: 2px;
    font-size: 15px;
  }

  .sk-orig {
    margin-left: 2px;
    font-size: 10px;
  }

  .sk-meta {
    font-size: 10px;
  }

  .coupon-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 7px;
  }

  .coupon {
    min-height: 60px;
  }

  .coupon-amt {
    width: 48px;
  }

  .coupon-amt strong {
    font-size: 17px;
  }

  .coupon-amt span {
    font-size: 9px;
  }

  .coupon-info {
    padding: 6px 4px 6px 6px;
  }

  .coupon-info strong {
    font-size: 11px;
  }

  .coupon-info span {
    font-size: 9.5px;
  }

  .coupon button {
    margin-right: 4px;
    padding: 3px 5px;
    font-size: 10px;
  }

  .service-bar {
    gap: 6px 12px;
    margin-top: 8px;
    padding: 8px 10px;
    font-size: 11px;
  }
}
</style>
