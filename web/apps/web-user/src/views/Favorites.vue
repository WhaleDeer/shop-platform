<template>
  <div class="page">
    <div class="page-title">我的收藏</div>
    <div v-loading="loading" class="product-grid">
      <div v-for="f in list" :key="f.id" class="product-card">
        <div class="thumb" @click="router.push(`/product/${f.spuId}`)">
          <img v-if="f.mainImage" :src="f.mainImage" :alt="f.name" />
          <span v-else>{{ f.name }}</span>
        </div>
        <div class="info">
          <div class="name" @click="router.push(`/product/${f.spuId}`)">{{ f.name }}</div>
          <div class="price">¥{{ f.minPrice }}</div>
          <div class="muted ellipsis">{{ f.shopName }}</div>
          <el-button size="small" @click="remove(f)">取消收藏</el-button>
        </div>
      </div>
    </div>
    <el-empty v-if="!loading && !list.length" description="还没有收藏商品" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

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

<style scoped>
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 12px;
}
</style>
