<template>
  <div>
    <div class="stat-grid">
      <div class="stat-card">
        <div class="label">注册用户数</div>
        <div class="value">{{ stats.userCount ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">待审核商家</div>
        <div class="value">{{ stats.pendingMerchantCount ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">正常营业商家</div>
        <div class="value">{{ stats.approvedMerchantCount ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">在售商品</div>
        <div class="value">{{ stats.productCount ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">今日订单</div>
        <div class="value">{{ stats.todayOrders ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">今日 GMV</div>
        <div class="value">{{ formatMoney(stats.todayGmv) }}</div>
      </div>
      <div class="stat-card">
        <div class="label">累计佣金</div>
        <div class="value">{{ formatMoney(stats.totalCommission) }}</div>
      </div>
      <div class="stat-card">
        <div class="label">待审提现</div>
        <div class="value">{{ stats.pendingWithdrawalCount ?? 0 }}</div>
      </div>
    </div>

    <h3 class="section-heading">常用入口</h3>
    <div class="quick-link-grid">
      <router-link to="/platform/merchants" class="stat-card quick-link-card">商家审核</router-link>
      <router-link to="/platform/seckills" class="stat-card quick-link-card">秒杀审核</router-link>
      <router-link to="/platform/finance/withdrawals" class="stat-card quick-link-card">提现审核</router-link>
      <router-link to="/platform/finance/reconciliation" class="stat-card quick-link-card">对账管理</router-link>
      <router-link to="/platform/orders" class="stat-card quick-link-card">平台订单</router-link>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatMoney } from '@shop/shared'
import { http } from '@/api/http'

interface AdminDashboard {
  userCount?: number
  pendingMerchantCount?: number
  approvedMerchantCount?: number
  productCount?: number
  todayOrders?: number
  todayGmv?: string
  totalCommission?: string
  pendingWithdrawalCount?: number
}

const stats = reactive<AdminDashboard>({})

onMounted(async () => {
  try {
    Object.assign(stats, await http.get<AdminDashboard>('/admin/dashboard'))
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
})
</script>
