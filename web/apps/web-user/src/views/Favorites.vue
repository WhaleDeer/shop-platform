<template>
  <div class="page">
    <div class="page-head"><h2>我的收藏</h2><span v-if="total">共 {{ total }} 件商品</span></div>
    <el-alert
      v-if="offSaleCount"
      type="warning"
      :closable="false"
      show-icon
      :title="`有 ${offSaleCount} 件收藏商品已下架或暂不可购买，可取消收藏`"
      style="margin-bottom: 12px"
    />
    <div v-if="loading && !list.length" class="product-grid">
      <ProductCardSkeleton v-for="i in 8" :key="i" />
    </div>
    <div v-else-if="list.length" class="product-grid">
      <ProductCard
        v-for="f in list"
        :key="f.id"
        :product="toProduct(f)"
        action-text="取消收藏"
        @action="remove(f)"
      />
    </div>
    <el-empty v-else-if="!loading" description="还没有收藏商品">
      <el-button type="primary" @click="router.push('/search')">去逛逛</el-button>
    </el-empty>
    <div v-if="list.length < total" style="text-align: center; margin-top: 14px">
      <el-button :loading="loading" @click="loadMore">加载更多</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import ProductCard from '@/components/ProductCard.vue'
import ProductCardSkeleton from '@/components/ProductCardSkeleton.vue'

interface FavoriteRow {
  id: number
  spuId: number
  merchantId?: number
  name: string
  mainImage: string | null
  minPrice: string
  shopName: string
  status?: string
}

const router = useRouter()
const list = ref<FavoriteRow[]>([])
const loading = ref(false)
const page = ref(1)
const pageSize = 20
const total = ref(0)

const offSaleCount = computed(() => list.value.filter((f) => f.status && f.status !== 'ON_SALE').length)

function toProduct(f: FavoriteRow) {
  return {
    id: f.spuId,
    merchantId: f.merchantId,
    name: f.name,
    mainImage: f.mainImage,
    minPrice: f.minPrice,
    shopName: f.shopName,
  }
}

async function fetchPage(target: number) {
  loading.value = true
  try {
    const data = await http.get<PageResult<FavoriteRow>>('/user/favorites', {
      params: { page: target, pageSize }
    })
    list.value = target === 1 ? data.list : [...list.value, ...data.list]
    total.value = data.total
    page.value = target
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function load() {
  await fetchPage(1)
}

async function loadMore() {
  await fetchPage(page.value + 1)
}

async function remove(f: FavoriteRow) {
  try {
    await http.delete(`/user/favorites/${f.spuId}`)
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
