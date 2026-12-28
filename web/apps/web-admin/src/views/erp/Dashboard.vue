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

  <h3 class="section-heading">常用入口</h3>
  <div class="quick-link-grid">
    <router-link to="/erp/shipments" class="stat-card quick-link-card">发货管理</router-link>
    <router-link to="/erp/purchase" class="stat-card quick-link-card">采购管理</router-link>
    <router-link to="/erp/inventory" class="stat-card quick-link-card">库存管理</router-link>
    <router-link to="/erp/stocktake" class="stat-card quick-link-card">库存盘点</router-link>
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
