<template>
  <div class="page">
    <div class="search-hero card">
      <div class="hero-title">鲸鹿商城 · 多商户精选好物</div>
      <div class="hero-search">
        <el-input v-model="keyword" placeholder="搜索商品名称，如：耳机" size="large" clearable @keyup.enter="search">
          <template #append><el-button @click="search">搜索</el-button></template>
        </el-input>
      </div>
    </div>

    <div class="section card categories">
      <div class="section-title">分类入口</div>
      <div class="category-row">
        <router-link v-for="c in categories" :key="c.id" :to="`/category/${c.id}`" class="category-chip">
          {{ c.name }}
        </router-link>
      </div>
    </div>

    <div v-if="seckills.length" id="seckill" class="section">
      <div class="section-title">限时秒杀</div>
      <div class="seckill-row">
        <div v-for="s in seckills" :key="s.id" class="seckill-card card" @click="router.push(`/product/${s.spuId}`)">
          <div class="thumb">
            <img v-if="s.mainImage" :src="s.mainImage" :alt="s.spuName" />
            <span v-else>{{ s.spuName }}</span>
          </div>
          <div class="name ellipsis">{{ s.spuName }}</div>
          <div class="seckill-price price">¥{{ s.seckillPrice }}</div>
          <div class="muted original">原价 ¥{{ s.originalPrice }}</div>
          <div class="muted stock">已售 {{ s.soldCount }} / {{ s.seckillStock }}</div>
        </div>
      </div>
    </div>

    <div class="section">
      <div class="section-title">推荐商品</div>
      <div class="product-grid">
        <div v-for="p in products" :key="p.id" class="product-card" @click="router.push(`/product/${p.id}`)">
          <div class="thumb">
            <img v-if="p.mainImage" :src="p.mainImage" :alt="p.name" />
            <span v-else>{{ p.name }}</span>
          </div>
          <div class="info">
            <div class="name">{{ p.name }}</div>
            <div class="price">¥{{ p.minPrice }}<template v-if="p.maxPrice && p.maxPrice !== p.minPrice"> 起</template></div>
            <div class="muted shop ellipsis">{{ p.shopName }}</div>
          </div>
        </div>
      </div>
      <el-empty v-if="!products.length && !loading" description="暂无商品" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type CategoryNode, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'

interface SeckillItem {
  id: number
  spuId: number
  spuName: string
  mainImage: string | null
  seckillPrice: string
  originalPrice: string
  soldCount: number
  seckillStock: number
}

const route = useRoute()
const router = useRouter()
const keyword = ref('')
const categories = ref<CategoryNode[]>([])
const seckills = ref<SeckillItem[]>([])
const products = ref<SpuItem[]>([])
const loading = ref(false)

function search() {
  const kw = keyword.value.trim()
  router.push({ path: '/search', query: kw ? { keyword: kw } : {} })
}

onMounted(async () => {
  loading.value = true
  try {
    const [cats, sec, spus] = await Promise.all([
      http.get<CategoryNode[]>('/catalog/categories'),
      http.get<SeckillItem[]>('/seckills/active'),
      http.get<PageResult<SpuItem>>('/catalog/spus', { params: { pageSize: 8, sort: 'sales' } })
    ])
    categories.value = cats
    seckills.value = sec
    products.value = spus.list
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
  if (route.query.focus === 'seckill') {
    document.getElementById('seckill')?.scrollIntoView({ behavior: 'smooth' })
  }
})
</script>

<style scoped>
.search-hero {
  text-align: center;
  padding: 24px 16px;
  background: linear-gradient(135deg, #dbeafe, #eff6ff);
  border: none;
}

.hero-title {
  font-size: 20px;
  font-weight: 700;
  margin-bottom: 12px;
}

.hero-search {
  max-width: 520px;
  margin: 0 auto;
}

.section {
  margin-top: 16px;
}

.section-title {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 10px;
}

.category-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.category-chip {
  padding: 6px 14px;
  border-radius: 16px;
  background: #eef2ff;
  color: var(--color-primary);
  font-size: 13px;
}

.seckill-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

@media (min-width: 768px) {
  .seckill-row {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

.seckill-card {
  cursor: pointer;
  padding: 10px;
}

.seckill-card .thumb {
  aspect-ratio: 1 / 1;
  background: #fef3c7;
  border-radius: 6px;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  font-size: 12px;
  color: #92400e;
}

.seckill-card .thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.seckill-card .name {
  margin-top: 6px;
  font-size: 13px;
}

.original {
  text-decoration: line-through;
  font-size: 12px;
}

.stock {
  font-size: 12px;
}

.shop {
  font-size: 12px;
}
</style>
