<template>
  <div class="page" v-loading="loading">
    <template v-if="detail">
      <div class="card top-card">
        <div class="gallery">
          <img v-if="detail.mainImage" :src="detail.mainImage" :alt="detail.name" />
          <div v-else class="placeholder">{{ detail.name }}</div>
        </div>
        <div class="info">
          <h1 class="title">{{ detail.name }}</h1>
          <div class="muted subtitle">{{ detail.subtitle }}</div>
          <div class="price-row">
            <template v-if="detail.seckill">
              <span class="seckill-price price">¥{{ detail.seckill.seckillPrice }}</span>
              <span class="original muted">¥{{ selectedSku?.price }}</span>
              <el-tag type="danger" size="small">秒杀进行中</el-tag>
            </template>
            <template v-else>
              <span class="price">¥{{ selectedSku?.price ?? detail.minPrice }}</span>
            </template>
          </div>
          <div class="muted">已售 {{ detail.salesCount ?? 0 }} · 评价 {{ detail.reviewSummary?.count ?? 0 }} 条 · 平均 {{ Number(detail.reviewSummary?.avgRating ?? 0).toFixed(1) }} 分</div>
          <div class="shop muted">店铺：{{ detail.shop?.shopName }}</div>

          <div class="sku-list">
            <el-button
              v-for="s in detail.skus"
              :key="s.id"
              :type="selectedSkuId === s.id ? 'primary' : 'default'"
              size="small"
              @click="selectedSkuId = s.id"
            >
              {{ s.name }}
            </el-button>
          </div>
          <div class="muted">库存：{{ selectedSku?.availableStock ?? 0 }}</div>

          <div class="qty-row">
            <span>数量</span>
            <el-input-number v-model="quantity" :min="1" :max="Math.max(1, selectedSku?.availableStock ?? 1)" />
          </div>

          <div class="actions">
            <el-button v-if="detail.seckill" type="danger" size="large" @click="openSeckill">立即抢购</el-button>
            <template v-else>
              <el-button type="primary" size="large" @click="addToCart(false)">加入购物车</el-button>
              <el-button type="danger" size="large" @click="addToCart(true)">立即购买</el-button>
            </template>
            <el-button size="large" @click="toggleFavorite">{{ detail.favorite ? '已收藏' : '收藏' }}</el-button>
          </div>
        </div>
      </div>

      <div class="card section">
        <div class="section-title">商品详情</div>
        <div class="description">{{ detail.description || '暂无详情' }}</div>
      </div>

      <div class="card section">
        <div class="section-title">商品评价（{{ totalReviews }}）</div>
        <div v-for="r in reviews" :key="r.id" class="review-item">
          <div class="review-head">
            <strong>{{ r.nickname }}</strong>
            <span class="muted">{{ formatTime(r.createdAt) }}</span>
            <span class="rating">{{ '★'.repeat(r.rating) }}{{ '☆'.repeat(5 - r.rating) }}</span>
          </div>
          <div>{{ r.content }}</div>
          <div v-if="r.replyContent" class="reply muted">商家回复：{{ r.replyContent }}</div>
        </div>
        <el-empty v-if="!reviews.length" description="暂无评价" :image-size="60" />
        <div v-if="totalReviews > reviews.length" class="more">
          <el-button link type="primary" @click="loadReviews(reviewPage + 1)">加载更多</el-button>
        </div>
      </div>

      <el-dialog v-model="seckillVisible" title="秒杀抢购" width="92%" style="max-width: 420px">
        <div class="muted">秒杀价 ¥{{ detail.seckill?.seckillPrice }}，每人限购 {{ detail.seckill?.perUserLimit }} 件</div>
        <el-form label-position="top" style="margin-top: 12px">
          <el-form-item label="数量">
            <el-input-number v-model="seckillQty" :min="1" :max="Math.max(1, Math.min(detail.seckill?.perUserLimit ?? 1, (detail.seckill?.seckillStock ?? 1) - (detail.seckill?.soldCount ?? 0)))" />
          </el-form-item>
          <el-form-item label="收货地址">
            <el-select v-model="seckillAddressId" placeholder="选择收货地址" style="width: 100%">
              <el-option v-for="a in addresses" :key="a.id" :label="`${a.receiver} ${a.phone} ${a.province}${a.city}${a.district}${a.detail}`" :value="a.id" />
            </el-select>
            <router-link to="/profile" class="muted" style="font-size: 12px">没有地址？去「我的」添加</router-link>
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="seckillVisible = false">取消</el-button>
          <el-button type="danger" :loading="seckillLoading" @click="submitSeckill">确认抢购</el-button>
        </template>
      </el-dialog>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, formatTime, type AddressItem, type PageResult, type SkuItem, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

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

interface ProductDetail extends SpuItem {
  shop: { id: number; shopName: string; logoUrl: string | null; description: string | null; notice: string | null }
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

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const detail = ref<ProductDetail | null>(null)
const loading = ref(false)
const selectedSkuId = ref<number | undefined>(undefined)
const quantity = ref(1)
const reviews = ref<ReviewItem[]>([])
const totalReviews = ref(0)
const reviewPage = ref(1)
const seckillVisible = ref(false)
const seckillQty = ref(1)
const seckillAddressId = ref<number | undefined>(undefined)
const seckillLoading = ref(false)
const addresses = ref<AddressItem[]>([])

const selectedSku = computed(() => detail.value?.skus.find((s) => s.id === selectedSkuId.value))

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
    if (data.seckill) {
      selectedSkuId.value = data.seckill.skuId
    } else if (!selectedSkuId.value && data.skus.length) {
      selectedSkuId.value = data.skus[0].id
    }
    await loadReviews(1)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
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
  if (!requireLogin() || !selectedSkuId.value) {
    return
  }
  try {
    await http.post('/cart/items', { skuId: selectedSkuId.value, quantity: quantity.value })
    ElMessage.success('已加入购物车')
    if (buyNow) {
      await router.push('/cart')
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function toggleFavorite() {
  if (!requireLogin() || !detail.value) {
    return
  }
  try {
    if (detail.value.favorite) {
      await http.delete(`/user/favorites/${detail.value.id}`)
      detail.value.favorite = false
    } else {
      await http.post(`/user/favorites/${detail.value.id}`)
      detail.value.favorite = true
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function openSeckill() {
  if (!requireLogin()) {
    return
  }
  try {
    addresses.value = await http.get<AddressItem[]>('/user/addresses')
    const def = addresses.value.find((a) => a.isDefault) ?? addresses.value[0]
    seckillAddressId.value = def?.id
    seckillQty.value = 1
    seckillVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载地址失败')
  }
}

async function submitSeckill() {
  if (!detail.value?.seckill || !seckillAddressId.value) {
    ElMessage.warning('请选择收货地址')
    return
  }
  seckillLoading.value = true
  try {
    const data = await http.post<{ orderNo: string }>('/orders/seckill', {
      activityId: detail.value.seckill.id,
      quantity: seckillQty.value,
      addressId: seckillAddressId.value
    })
    seckillVisible.value = false
    ElMessage.success('抢购成功，请尽快支付')
    await router.push(`/orders/${data.orderNo}`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '抢购失败')
  } finally {
    seckillLoading.value = false
  }
}

onMounted(loadDetail)
</script>

<style scoped>
.top-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

@media (min-width: 768px) {
  .top-card {
    flex-direction: row;
  }
}

.gallery {
  width: 100%;
  aspect-ratio: 1 / 1;
  background: #eef2ff;
  border-radius: var(--radius);
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
}

@media (min-width: 768px) {
  .gallery {
    width: 360px;
    flex-shrink: 0;
  }
}

.gallery img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.placeholder {
  color: #94a3b8;
  padding: 16px;
  text-align: center;
}

.info {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.title {
  margin: 0;
  font-size: 20px;
}

.price-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 22px;
}

.seckill-price {
  color: var(--color-price);
}

.original {
  text-decoration: line-through;
  font-size: 13px;
}

.sku-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 6px;
}

.qty-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 8px;
}

.section {
  margin-top: 16px;
}

.section-title {
  font-weight: 600;
  font-size: 16px;
  margin-bottom: 10px;
}

.description {
  white-space: pre-wrap;
  color: var(--color-text);
}

.review-item {
  padding: 10px 0;
  border-bottom: 1px solid var(--color-border);
}

.review-head {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-bottom: 4px;
}

.rating {
  color: #f59e0b;
}

.reply {
  margin-top: 4px;
  background: #f8fafc;
  padding: 6px 8px;
  border-radius: 6px;
}

.more {
  text-align: center;
  margin-top: 8px;
}
</style>
