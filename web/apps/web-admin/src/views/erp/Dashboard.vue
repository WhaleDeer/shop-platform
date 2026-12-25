<template>
  <div class="stat-grid">
    <div class="stat-card">
      <div class="label">待发货订单</div>
      <div class="value">{{ stats.pendingShip ?? 0 }}</div>
    </div>
    <div class="stat-card">
      <div class="label">已发货订单</div>
      <div class="value">{{ stats.shippedCount ?? 0 }}</div>
    </div>
    <div class="stat-card">
      <div class="label">库存预警 SKU</div>
      <div class="value">{{ stats.lowStockCount ?? 0 }}</div>
    </div>
    <div class="stat-card">
      <div class="label">进行中采购单</div>
      <div class="value">{{ stats.pendingPurchaseCount ?? 0 }}</div>
    </div>
    <div class="stat-card">
      <div class="label">仓库数量</div>
      <div class="value">{{ stats.warehouseCount ?? 0 }}</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '@shop/shared'
import { http } from '@/api/http'

interface ErpDashboard {
  pendingShip?: number
  shippedCount?: number
  lowStockCount?: number
  pendingPurchaseCount?: number
  warehouseCount?: number
}

const stats = reactive<ErpDashboard>({})

onMounted(async () => {
  try {
    Object.assign(stats, await http.get<ErpDashboard>('/erp/dashboard'))
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
})
</script>
