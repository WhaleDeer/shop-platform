<template>
  <div class="page">
    <div class="page-title">我的售后</div>
    <div v-loading="loading">
      <div v-for="a in list" :key="a.id" class="card item" @click="router.push(`/after-sales/${a.afterSaleNo}`)">
        <div class="head">
          <span class="muted">{{ a.afterSaleNo }}</span>
          <el-tag size="small" :type="tagType(a.status)">{{ AFTER_SALE_STATUS[a.status] ?? a.status }}</el-tag>
        </div>
        <div class="name">{{ a.spuName }}（{{ a.skuName }}）</div>
        <div class="row">
          <span class="muted">{{ a.shopName }} · {{ AFTER_SALE_TYPE[a.type] ?? a.type }}</span>
          <span class="price">¥{{ a.refundAmount }}</span>
        </div>
      </div>
    </div>
    <el-empty v-if="!loading && !list.length" description="暂无售后记录" />
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="prev, pager, next" background small @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { AFTER_SALE_STATUS, AFTER_SALE_TYPE, ApiError, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface AfterSaleRow {
  id: number
  afterSaleNo: string
  spuName: string
  skuName: string
  shopName: string
  type: string
  refundAmount: string
  status: string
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
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 12px;
}

.item {
  margin-bottom: 10px;
  cursor: pointer;
}

.head,
.row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.name {
  margin: 6px 0;
}

.pager {
  display: flex;
  justify-content: center;
  margin-top: 12px;
}
</style>
