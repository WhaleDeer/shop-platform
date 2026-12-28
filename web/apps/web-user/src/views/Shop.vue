<template>
  <div class="page shop-page" v-loading="shopLoading">
    <div v-if="notFound && !shopLoading" class="card">
      <el-empty description="店铺不存在或已关闭">
        <el-button type="primary" @click="router.push('/')">返回首页</el-button>
      </el-empty>
    </div>

    <template v-else-if="shop">
      <div class="shop-hero">
        <div class="shop-logo">
          <img v-if="shop.logoUrl" :src="shop.logoUrl" :alt="shop.shopName">
          <span v-else>{{ shop.shopName.slice(0, 1) }}</span>
        </div>
        <div class="shop-info">
          <h1>{{ shop.shopName }}</h1>
          <p v-if="shop.notice" class="shop-notice">
            <el-tag size="small" type="danger">公告</el-tag>
            <span>{{ shop.notice }}</span>
          </p>
          <p v-if="shop.description" class="shop-desc">{{ shop.description }}</p>
        </div>
      </div>

      <div class="shop-toolbar">
        <form class="shop-search" @submit.prevent="search">
          <el-input v-model="query.keyword" placeholder="搜索本店商品" clearable aria-label="搜索本店商品" />
          <el-button type="primary" native-type="submit">搜索</el-button>
        </form>
        <div class="shop-sorts">
          <button type="button" class="sort-btn" :class="{ active: query.sort === '' }" @click="pickSort('default')">综合排序</button>
          <button type="button" class="sort-btn" :class="{ active: query.sort === 'sales' }" @click="pickSort('sales')">销量</button>
          <button type="button" class="sort-btn" :class="{ active: query.sort === 'price_asc' || query.sort === 'price_desc' }" @click="pickSort('price')">
            价格<span class="arrow">{{ priceArrow }}</span>
          </button>
        </div>
        <span class="shop-total">共 <strong>{{ total }}</strong> 件商品</span>
      </div>

      <div v-if="listLoading && !list.length" class="product-grid">
        <ProductCardSkeleton v-for="i in 8" :key="i" />
      </div>
      <div v-else-if="list.length" class="product-grid">
        <ProductCard v-for="p in list" :key="p.id" :product="p" />
      </div>
      <el-empty v-else-if="!listLoading" description="该店铺暂无匹配商品">
        <el-button v-if="query.keyword" @click="clearKeyword">清空搜索</el-button>
      </el-empty>

      <div v-if="total > query.pageSize" class="pager">
        <el-pagination
          v-model:current-page="query.page"
          :page-size="query.pageSize"
          :total="total"
          layout="prev, pager, next"
          background
          @current-change="loadProducts"
        />
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'
import ProductCard from '@/components/ProductCard.vue'
import ProductCardSkeleton from '@/components/ProductCardSkeleton.vue'

interface ShopInfo {
  id: number
  shopName: string
  logoUrl: string | null
  description: string | null
  notice: string | null
}

const route = useRoute()
const router = useRouter()
const shop = ref<ShopInfo | null>(null)
const notFound = ref(false)
const shopLoading = ref(false)
const listLoading = ref(false)
const list = ref<SpuItem[]>([])
const total = ref(0)
const query = reactive({ keyword: '', sort: '', page: 1, pageSize: 12 })

const priceArrow = computed(() => (query.sort === 'price_asc' ? '↑' : query.sort === 'price_desc' ? '↓' : '↕'))

async function loadShop() {
  const id = Number(route.params.id)
  if (!Number.isInteger(id) || id <= 0) {
    notFound.value = true
    shop.value = null
    return
  }
  shopLoading.value = true
  notFound.value = false
  try {
    shop.value = await http.get<ShopInfo>(`/catalog/shops/${id}`)
    query.keyword = ''
    query.sort = ''
    query.page = 1
    await loadProducts()
  } catch (e) {
    if (e instanceof ApiError && e.status === 404) {
      shop.value = null
      notFound.value = true
    } else {
      shop.value = null
      notFound.value = true
      ElMessage.error(e instanceof ApiError ? e.message : '店铺加载失败')
    }
  } finally {
    shopLoading.value = false
  }
}

async function loadProducts() {
  const merchantId = Number(route.params.id)
  listLoading.value = true
  try {
    const params: Record<string, string | number> = {
      merchantId,
      page: query.page,
      pageSize: query.pageSize,
    }
    if (query.keyword.trim()) {
      params.keyword = query.keyword.trim()
    }
    if (query.sort) {
      params.sort = query.sort
    }
    const data = await http.get<PageResult<SpuItem>>('/catalog/spus', { params })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '商品加载失败')
  } finally {
    listLoading.value = false
  }
}

function search() {
  query.page = 1
  loadProducts()
}

function clearKeyword() {
  query.keyword = ''
  query.page = 1
  loadProducts()
}

function pickSort(kind: 'default' | 'sales' | 'price') {
  if (kind === 'price') {
    query.sort = query.sort === 'price_asc' ? 'price_desc' : 'price_asc'
  } else if (kind === 'default') {
    query.sort = ''
  } else {
    query.sort = kind
  }
  query.page = 1
  loadProducts()
}

watch(() => route.params.id, (id, oldId) => {
  if (id && id !== oldId) {
    loadShop()
  }
})

onMounted(loadShop)
</script>

<style scoped>
.shop-hero {
  display: flex;
  align-items: flex-start;
  gap: 14px;
  margin-bottom: 12px;
  padding: 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  border-top: 2px solid var(--brand);
  background: var(--surface);
}

.shop-logo {
  width: 68px;
  height: 68px;
  flex-shrink: 0;
  border: 1px solid rgba(225, 37, 27, 0.22);
  border-radius: 50%;
  overflow: hidden;
  background: var(--brand-light);
  color: var(--brand);
  font-size: 24px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.shop-logo img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.shop-info {
  min-width: 0;
}

.shop-info h1 {
  margin: 0 0 6px;
  font-size: var(--font-xl);
  line-height: 1.3;
}

.shop-notice {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 0 0 5px;
  font-size: var(--font-sm);
  color: var(--text-2);
  line-height: 1.5;
}

.shop-notice .el-tag {
  flex-shrink: 0;
}

.shop-desc {
  margin: 0;
  font-size: var(--font-xs);
  color: var(--color-muted);
  line-height: 1.6;
}

.shop-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 12px;
  padding: 8px 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.shop-search {
  display: flex;
  gap: 8px;
  width: 320px;
  max-width: 100%;
}

.shop-search :deep(.el-input) {
  flex: 1;
}

.shop-sorts {
  display: flex;
  align-items: center;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  overflow: hidden;
}

.sort-btn {
  height: 32px;
  padding: 0 12px;
  border: 0;
  border-right: 1px solid var(--color-border);
  background: transparent;
  color: var(--text-2);
  font-size: var(--font-xs);
  white-space: nowrap;
  cursor: pointer;
}

.sort-btn:last-child {
  border-right: 0;
}

.sort-btn.active {
  color: var(--brand);
  font-weight: 700;
}

.sort-btn .arrow {
  margin-left: 2px;
  font-size: 11px;
  color: var(--text-4);
}

.shop-total {
  margin-left: auto;
  font-size: var(--font-xs);
  color: var(--color-muted);
  white-space: nowrap;
}

.shop-total strong {
  color: var(--brand);
}

@media (max-width: 767px) {
  .shop-hero {
    padding: 12px;
    gap: 10px;
  }

  .shop-logo {
    width: 52px;
    height: 52px;
    font-size: 20px;
  }

  .shop-info h1 {
    font-size: var(--font-lg);
  }

  .shop-toolbar {
    gap: 8px;
    padding: 8px;
  }

  .shop-search {
    width: 100%;
  }

  .shop-total {
    margin-left: 0;
  }
}
</style>
