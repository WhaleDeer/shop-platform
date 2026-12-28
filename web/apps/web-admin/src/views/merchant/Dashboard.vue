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

    <h3 class="section-heading">常用入口</h3>
    <div class="quick-link-grid">
      <router-link to="/merchant/products" class="stat-card quick-link-card">商品管理</router-link>
      <router-link to="/merchant/orders" class="stat-card quick-link-card">订单管理</router-link>
      <router-link to="/merchant/after-sales" class="stat-card quick-link-card">售后管理</router-link>
      <router-link to="/merchant/coupons" class="stat-card quick-link-card">营销活动</router-link>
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
