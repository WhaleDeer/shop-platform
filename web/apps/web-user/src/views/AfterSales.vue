<template>
  <div class="page after-sales-page">
    <div class="page-head">
      <h2>我的售后</h2>
      <span>查看退款与退货进度</span>
    </div>

    <div v-loading="loading" class="as-wrap">
      <div v-for="a in list" :key="a.id" class="card as-card" @click="router.push(`/after-sales/${a.afterSaleNo}`)">
        <div class="as-card-head">
          <span class="muted">售后单号 {{ a.afterSaleNo }}</span>
          <el-tag size="small" :type="tagType(a.status)">{{ AFTER_SALE_STATUS[a.status] ?? a.status }}</el-tag>
        </div>
        <div class="as-card-body">
          <div class="as-thumb">
            <img v-if="a.skuImage" :src="a.skuImage" :alt="a.spuName">
            <span v-else>{{ a.spuName.slice(0, 2) }}</span>
          </div>
          <div class="as-info">
            <div class="as-name">{{ a.spuName }}<span class="muted">（{{ a.skuName }}）</span></div>
            <div class="as-meta">
              <span>{{ a.shopName }}</span>
              <span class="tag tag-red">{{ AFTER_SALE_TYPE[a.type] ?? a.type }}</span>
            </div>
            <div v-if="a.createdAt" class="muted as-time">{{ formatTime(a.createdAt) }}</div>
          </div>
          <div class="as-side">
            <span class="price as-amount">¥{{ a.refundAmount }}</span>
            <span class="as-link">查看详情<AppIcon name="chev" /></span>
          </div>
        </div>
      </div>
    </div>

    <el-empty v-if="!loading && !list.length" description="暂无售后记录">
      <el-button type="primary" @click="router.push('/orders')">查看我的订单</el-button>
    </el-empty>

    <div v-if="total > 10" class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="prev, pager, next" background small @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { AFTER_SALE_STATUS, AFTER_SALE_TYPE, ApiError, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'

interface AfterSaleRow {
  id: number
  afterSaleNo: string
  spuName: string
  skuName: string
  skuImage?: string | null
  shopName: string
  type: string
  refundAmount: string
  status: string
  createdAt?: string
}

const router = useRouter()
const list = ref<AfterSaleRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)

function tagType(s: string) {
  if (s === 'REFUNDED') return 'success'
  if (s === 'REJECTED') return 'danger'
  if (s === 'CANCELLED') return 'info'
  return 'warning'
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<AfterSaleRow>>('/after-sales', { params: { page: page.value, pageSize: 10 } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.as-wrap {
  min-height: 120px;
}

.as-card {
  margin-bottom: 10px;
  cursor: pointer;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.as-card:hover {
  border-color: var(--brand);
  box-shadow: var(--shadow-card);
}

.as-card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  padding-bottom: 8px;
  margin-bottom: 10px;
  border-bottom: 1px solid var(--color-border);
  font-size: var(--font-xs);
}

.as-card-body {
  display: flex;
  align-items: center;
  gap: 12px;
}

.as-thumb {
  width: 56px;
  height: 56px;
  flex-shrink: 0;
  border-radius: var(--radius-md);
  overflow: hidden;
  background: var(--brand-light);
  color: var(--brand);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
}

.as-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.as-info {
  flex: 1;
  min-width: 0;
}

.as-name {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.as-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 4px;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.as-time {
  margin-top: 4px;
  font-size: var(--font-xs);
}

.as-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
  flex-shrink: 0;
}

.as-amount {
  font-size: var(--font-lg);
}

.as-link {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.as-link .app-icon {
  font-size: 11px;
}

@media (max-width: 767px) {
  .as-card-body {
    flex-wrap: wrap;
  }

  .as-side {
    width: 100%;
    flex-direction: row;
    justify-content: space-between;
    align-items: center;
    padding-top: 8px;
    border-top: 1px dashed var(--color-border);
  }
}
</style>
