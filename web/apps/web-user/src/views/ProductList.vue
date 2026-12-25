<template>
  <div class="page">
    <div class="card toolbar">
      <el-input v-model="query.keyword" placeholder="搜索商品" style="width: 180px" clearable @keyup.enter="search" />
      <el-input v-model="query.minPrice" placeholder="最低价" style="width: 90px" />
      <el-input v-model="query.maxPrice" placeholder="最高价" style="width: 90px" />
      <el-select v-model="query.sort" style="width: 130px" @change="search">
        <el-option label="综合排序" value="" />
        <el-option label="销量优先" value="sales" />
        <el-option label="价格从低到高" value="price_asc" />
        <el-option label="价格从高到低" value="price_desc" />
        <el-option label="最新上架" value="new" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>

    <div v-loading="loading" class="product-grid">
      <div v-for="p in list" :key="p.id" class="product-card" @click="router.push(`/product/${p.id}`)">
        <div class="thumb">
          <img v-if="p.mainImage" :src="p.mainImage" :alt="p.name" />
          <span v-else>{{ p.name }}</span>
        </div>
        <div class="info">
          <div class="name">{{ p.name }}</div>
          <div class="price">¥{{ p.minPrice }}<template v-if="p.maxPrice && p.maxPrice !== p.minPrice"> 起</template></div>
          <div class="muted ellipsis">{{ p.shopName }} · 已售 {{ p.salesCount ?? 0 }}</div>
        </div>
      </div>
    </div>
    <el-empty v-if="!loading && !list.length" description="没有找到相关商品" />
    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        :page-size="query.pageSize"
        :total="total"
        layout="prev, pager, next"
        background
        small
        @current-change="load"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'

const route = useRoute()
const router = useRouter()
const list = ref<SpuItem[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ keyword: '', minPrice: '', maxPrice: '', sort: '', page: 1, pageSize: 12 })

async function load() {
  loading.value = true
  try {
    const params: Record<string, string | number> = { page: query.page, pageSize: query.pageSize }
    if (query.keyword) params.keyword = query.keyword
    if (query.minPrice) params.minPrice = query.minPrice
    if (query.maxPrice) params.maxPrice = query.maxPrice
    if (query.sort) params.sort = query.sort
    const categoryId = route.params.id
    if (categoryId) params.categoryId = String(categoryId)
    const data = await http.get<PageResult<SpuItem>>('/catalog/spus', { params })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function syncFromRoute() {
  query.keyword = typeof route.query.keyword === 'string' ? route.query.keyword : ''
  query.page = 1
  load()
}

watch(() => [route.params.id, route.query.keyword], syncFromRoute)
onMounted(syncFromRoute)
</script>

<style scoped>
.pager {
  display: flex;
  justify-content: center;
  margin-top: 16px;
}
</style>
