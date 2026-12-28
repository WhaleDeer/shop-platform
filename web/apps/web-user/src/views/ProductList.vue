<template>
  <div class="page list-page">
    <div class="crumb">
      <router-link to="/">首页</router-link>
      <AppIcon name="chev" />
      <router-link to="/search">全部商品</router-link>
      <template v-if="query.keyword || activeCategoryName">
        <AppIcon name="chev" />
        <span>{{ resultTitle }}</span>
      </template>
    </div>

    <SearchSuggest v-model="query.keyword" class="list-search" compact @search="onSuggestSearch" />

    <div class="filter-card">
      <div class="filter-row">
        <span class="fl-label">分类</span>
        <div class="fchips">
          <router-link to="/search" class="fchip" :class="{ active: !activeCategoryId && !query.keyword }">全部</router-link>
          <router-link
            v-for="c in categories"
            :key="c.id"
            :to="`/category/${c.id}`"
            class="fchip"
            :class="{ active: activeCategoryId === c.id }"
          >
            {{ c.name }}
          </router-link>
        </div>
      </div>
      <div class="filter-row">
        <span class="fl-label">价格</span>
        <div class="fchips">
          <button
            v-for="p in priceOptions"
            :key="p.label"
            type="button"
            class="fchip"
            :class="{ active: query.minPrice === p.min && query.maxPrice === p.max }"
            @click="pickPrice(p.min, p.max)"
          >
            {{ p.label }}
          </button>
        </div>
        <div class="price-range">
          <span>¥</span>
          <input v-model="priceMin" aria-label="最低价" inputmode="decimal">
          <span>-</span>
          <input v-model="priceMax" aria-label="最高价" inputmode="decimal">
          <button type="button" @click="applyCustomPrice">确定</button>
        </div>
      </div>
    </div>

    <div class="sort-bar">
      <button type="button" class="sort-btn" :class="{ active: query.sort === '' }" @click="pickSort('default')">综合排序</button>
      <button type="button" class="sort-btn" :class="{ active: query.sort === 'sales' }" @click="pickSort('sales')">销量</button>
      <button type="button" class="sort-btn" :class="{ active: query.sort === 'price_asc' || query.sort === 'price_desc' }" @click="pickSort('price')">
        价格<span class="arrow">{{ priceArrow }}</span>
      </button>
      <button type="button" class="sort-btn" :class="{ active: query.sort === 'new' }" @click="pickSort('new')">新品</button>
      <span class="sort-result">共 <strong>{{ total }}</strong> 件商品</span>
    </div>

    <div v-if="loading && !list.length" class="product-grid">
      <ProductCardSkeleton v-for="i in 8" :key="i" />
    </div>
    <div v-else-if="list.length" class="product-grid">
      <ProductCard
        v-for="p in list"
        :key="p.id"
        :product="p"
        :seckill-price="seckillPriceFor(p.id)"
        :coupon-eligible="couponEligible(p)"
      />
    </div>
    <el-empty v-else-if="!loading" description="没有找到相关商品">
      <div class="empty-hot">
        <span class="muted">试试搜索：</span>
        <button v-for="w in HOT_WORDS" :key="w" type="button" class="empty-hot-word" @click="quickSearch(w)">{{ w }}</button>
      </div>
      <el-button @click="resetFilters">重置筛选</el-button>
    </el-empty>

    <div v-if="total > query.pageSize" class="pager">
      <el-pagination
        v-model:current-page="query.page"
        :page-size="query.pageSize"
        :total="total"
        layout="prev, pager, next"
        background
        @current-change="load"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type CategoryNode, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'
import ProductCard from '@/components/ProductCard.vue'
import ProductCardSkeleton from '@/components/ProductCardSkeleton.vue'
import SearchSuggest from '@/components/SearchSuggest.vue'
import { HOT_WORDS } from '@/utils/search'

interface SeckillItem {
  spuId: number
  seckillPrice: string
}

interface ClaimableCoupon {
  merchantId: number | null
  thresholdAmount: string
}

const route = useRoute()
const router = useRouter()
const list = ref<SpuItem[]>([])
const total = ref(0)
const loading = ref(false)
const categories = ref<CategoryNode[]>([])
const seckills = ref<SeckillItem[]>([])
const coupons = ref<ClaimableCoupon[]>([])
const query = reactive({ keyword: '', minPrice: '', maxPrice: '', sort: '', page: 1, pageSize: 12 })
const priceMin = ref('')
const priceMax = ref('')
const priceOptions = [
  { label: '0-100', min: '0', max: '100' },
  { label: '100-500', min: '100', max: '500' },
  { label: '500-2000', min: '500', max: '2000' },
  { label: '2000以上', min: '2000', max: '' },
]

function findCategory(nodes: CategoryNode[], id: number | null): CategoryNode | null {
  if (!id) {
    return null
  }
  for (const node of nodes) {
    if (node.id === id) {
      return node
    }
    if (node.children?.length) {
      const hit = findCategory(node.children, id)
      if (hit) {
        return hit
      }
    }
  }
  return null
}

const activeCategoryId = computed(() => (route.params.id ? Number(route.params.id) : null))
const activeCategoryName = computed(() => findCategory(categories.value, activeCategoryId.value)?.name ?? '')
const resultTitle = computed(() => {
  if (query.keyword) {
    return `搜索“${query.keyword}”`
  }
  return activeCategoryName.value || '全部商品'
})
const priceArrow = computed(() => (query.sort === 'price_asc' ? '↑' : query.sort === 'price_desc' ? '↓' : '↕'))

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

async function loadMeta() {
  try {
    categories.value = await http.get<CategoryNode[]>('/catalog/categories')
  } catch {
    // 分类加载失败不阻塞商品列表
  }
  try {
    seckills.value = await http.get<SeckillItem[]>('/seckills/active')
  } catch {
    // 秒杀加载失败不阻塞商品列表
  }
  try {
    coupons.value = await http.get<ClaimableCoupon[]>('/coupons/claimable')
  } catch {
    // 优惠券加载失败不阻塞商品列表
  }
}

async function load() {
  loading.value = true
  try {
    const params: Record<string, string | number> = { page: query.page, pageSize: query.pageSize }
    if (query.keyword) {
      params.keyword = query.keyword
    }
    if (query.minPrice) {
      params.minPrice = query.minPrice
    }
    if (query.maxPrice) {
      params.maxPrice = query.maxPrice
    }
    if (query.sort) {
      params.sort = query.sort
    }
    const categoryId = route.params.id
    if (categoryId) {
      params.categoryId = String(categoryId)
    }
    const data = await http.get<PageResult<SpuItem>>('/catalog/spus', { params })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function syncFromRoute() {
  query.keyword = typeof route.query.keyword === 'string' ? route.query.keyword : ''
  query.minPrice = ''
  query.maxPrice = ''
  query.sort = ''
  priceMin.value = ''
  priceMax.value = ''
  query.page = 1
  load()
}

function search() {
  query.page = 1
  load()
}

function onSuggestSearch(kw: string) {
  query.keyword = kw
  query.page = 1
  load()
}

function quickSearch(word: string) {
  query.keyword = word
  query.page = 1
  load()
}

function pickSort(kind: 'default' | 'sales' | 'price' | 'new') {
  if (kind === 'price') {
    query.sort = query.sort === 'price_asc' ? 'price_desc' : 'price_asc'
  } else if (kind === 'default') {
    query.sort = ''
  } else {
    query.sort = kind
  }
  query.page = 1
  load()
}

function pickPrice(min: string, max: string) {
  query.minPrice = min
  query.maxPrice = max
  priceMin.value = min
  priceMax.value = max
  query.page = 1
  load()
}

function applyCustomPrice() {
  query.minPrice = priceMin.value.trim()
  query.maxPrice = priceMax.value.trim()
  query.page = 1
  load()
}

function resetFilters() {
  query.keyword = ''
  query.minPrice = ''
  query.maxPrice = ''
  query.sort = ''
  priceMin.value = ''
  priceMax.value = ''
  query.page = 1
  if (route.params.id || route.query.keyword) {
    router.push('/search')
  } else {
    load()
  }
}

watch(() => [route.params.id, route.query.keyword], syncFromRoute)
onMounted(() => {
  loadMeta()
  syncFromRoute()
})
</script>

<style scoped>
.crumb {
  margin-bottom: 8px;
}

.list-search {
  margin-bottom: 10px;
}

.empty-hot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 6px;
  margin-bottom: 10px;
  font-size: var(--font-xs);
}

.empty-hot-word {
  padding: 2px 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-pill);
  background: var(--surface-subtle);
  color: var(--text-2);
  font-size: var(--font-xs);
  cursor: pointer;
}

.empty-hot-word:hover {
  border-color: rgba(225, 37, 27, 0.35);
  background: var(--brand-soft);
  color: var(--brand);
}

.filter-card {
  margin-bottom: 10px;
  padding: 2px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.filter-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 7px 0;
  border-bottom: 1px dashed var(--color-border);
  font-size: var(--font-xs);
}

.filter-row:last-child {
  border-bottom: 0;
}

.fl-label {
  flex-shrink: 0;
  width: 38px;
  padding-top: 2px;
  color: var(--color-muted);
}

.fchips {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
}

.fchip {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-2);
  font-size: var(--font-xs);
  line-height: 1.5;
  white-space: nowrap;
  cursor: pointer;
}

.fchip:hover {
  color: var(--brand);
}

.fchip.active {
  background: var(--brand);
  color: var(--surface);
}

.price-range {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-left: 4px;
  color: var(--color-muted);
}

.price-range input {
  width: 62px;
  height: 24px;
  padding: 0 6px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  outline: 0;
  color: var(--color-text);
  font-size: var(--font-xs);
}

.price-range input:focus {
  border-color: var(--brand);
}

.price-range button {
  height: 24px;
  padding: 0 10px;
  border: 0;
  border-radius: var(--radius-sm);
  background: var(--surface-subtle);
  color: var(--text-2);
  font-size: var(--font-xs);
  cursor: pointer;
}

.price-range button:hover {
  color: var(--brand);
}

.sort-bar {
  display: flex;
  align-items: center;
  height: 38px;
  margin-bottom: 10px;
  padding: 0 8px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  font-size: var(--font-sm);
  overflow-x: auto;
}

.sort-btn {
  display: flex;
  align-items: center;
  gap: 3px;
  height: 38px;
  padding: 0 14px;
  border: 0;
  border-right: 1px solid var(--color-border);
  background: transparent;
  color: var(--text-2);
  font-size: var(--font-sm);
  white-space: nowrap;
  cursor: pointer;
}

.sort-btn.active {
  color: var(--brand);
  font-weight: 700;
}

.sort-btn .arrow {
  font-size: 11px;
  color: var(--text-4);
}

.sort-result {
  margin-left: auto;
  padding-left: 10px;
  color: var(--color-muted);
  font-size: var(--font-xs);
  white-space: nowrap;
}

.sort-result strong {
  color: var(--brand);
}

@media (max-width: 767px) {
  .filter-card {
    margin-bottom: 8px;
    padding: 0 8px;
    overflow: hidden;
  }

  .filter-row {
    gap: 6px;
    padding: 6px 0;
  }

  .fl-label {
    width: 30px;
    padding-top: 3px;
    font-size: 11px;
  }

  .fchips {
    flex-wrap: nowrap;
    width: 100%;
    gap: 4px;
    padding-bottom: 2px;
    overflow-x: auto;
  }

  .fchip {
    padding: 2px 8px;
    font-size: 11px;
    flex-shrink: 0;
  }

  .price-range {
    display: none;
  }

  .sort-bar {
    height: 36px;
    margin-bottom: 8px;
    padding: 0 2px;
  }

  .sort-btn {
    height: 36px;
    padding: 0 10px;
    font-size: var(--font-xs);
  }

  .sort-result {
    padding-left: 6px;
    font-size: 11px;
  }
}
</style>
