<template>
  <div>
    <div class="stat-grid">
      <div class="stat-card">
        <div class="label">今日订单</div>
        <div class="value">{{ stats.todayOrders ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">今日销售额</div>
        <div class="value">{{ formatMoney(stats.todaySales) }}</div>
      </div>
      <div class="stat-card">
        <div class="label">待发货订单</div>
        <div class="value">{{ stats.pendingShip ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">待处理售后</div>
        <div class="value">{{ stats.pendingAfterSale ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">库存预警 SKU</div>
        <div class="value">{{ stats.lowStockCount ?? 0 }}</div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatMoney } from '@shop/shared'
import { http } from '@/api/http'

interface MerchantDashboard {
  todayOrders?: number
  todaySales?: string
  pendingShip?: number
  pendingAfterSale?: number
  lowStockCount?: number
}

const stats = reactive<MerchantDashboard>({})

onMounted(async () => {
  try {
    const data = await http.get<MerchantDashboard>('/merchant/dashboard')
    Object.assign(stats, data)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
})
</script>
