<template>
  <div class="page">
    <div class="page-head"><h2>我的收藏</h2><span v-if="list.length">共 {{ list.length }} 件商品</span></div>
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
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import ProductCard from '@/components/ProductCard.vue'
import ProductCardSkeleton from '@/components/ProductCardSkeleton.vue'

interface FavoriteRow {
  id: number
  spuId: number
  name: string
  mainImage: string | null
  minPrice: string
  shopName: string
}

const router = useRouter()
const list = ref<FavoriteRow[]>([])
const loading = ref(false)

function toProduct(f: FavoriteRow) {
  return {
    id: f.spuId,
    name: f.name,
    mainImage: f.mainImage,
    minPrice: f.minPrice,
    shopName: f.shopName,
  }
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<FavoriteRow>>('/user/favorites', { params: { pageSize: 50 } })
    list.value = data.list
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function remove(f: FavoriteRow) {
  try {
    await http.delete(`/user/favorites/${f.spuId}`)
    list.value = list.value.filter((x) => x.id !== f.id)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
