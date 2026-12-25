<template>
  <el-container class="layout">
    <el-aside width="210px" class="aside">
      <div class="brand">鲸鹿商城</div>
      <div class="role-tag">{{ roleLabel }}</div>
      <el-menu :default-active="route.path" router background-color="#1e293b" text-color="#cbd5e1" active-text-color="#ffffff">
        <el-menu-item v-for="item in menus" :key="item.path" :index="item.path">{{ item.label }}</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <div class="header-title">{{ currentTitle }}</div>
        <div class="header-right">
          <span class="user-name">{{ auth.profile?.nickname }}（{{ auth.profile?.loginName }}）</span>
          <el-button size="small" @click="logout">退出登录</el-button>
        </div>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

interface MenuItem {
  path: string
  label: string
}

const menus = computed<MenuItem[]>(() => {
  if (auth.role === 'ADMIN') {
    const items: MenuItem[] = [
      { path: '/platform/dashboard', label: '平台概览' },
      { path: '/platform/users', label: '用户管理' },
      { path: '/platform/merchants', label: '商家管理' },
      { path: '/platform/categories', label: '类目管理' },
      { path: '/platform/coupons', label: '平台券' },
      { path: '/platform/seckills', label: '秒杀审核' },
      { path: '/platform/orders', label: '平台订单' },
      { path: '/platform/finance/settlements', label: '结算管理' },
      { path: '/platform/finance/withdrawals', label: '提现审核' },
      { path: '/platform/finance/reconciliation', label: '对账管理' },
      { path: '/platform/finance/sim-trades', label: '模拟交易' },
      { path: '/platform/audit-logs', label: '操作日志' },
      { path: '/platform/reports', label: '平台报表' }
    ]
    if (auth.isSuper) {
      items.push({ path: '/platform/configs', label: '平台配置' })
    }
    return items
  }
  if (auth.role === 'MERCHANT') {
    const items: MenuItem[] = [
      { path: '/merchant/dashboard', label: '工作台' },
      { path: '/merchant/shop', label: '店铺设置' },
      { path: '/merchant/products', label: '商品管理' },
      { path: '/merchant/coupons', label: '优惠券' },
      { path: '/merchant/promotions', label: '满减活动' },
      { path: '/merchant/seckills', label: '秒杀活动' },
      { path: '/merchant/orders', label: '订单管理' },
      { path: '/merchant/after-sales', label: '售后管理' },
      { path: '/merchant/reviews', label: '评价管理' }
    ]
    if (auth.staff?.staffRole === 'OWNER') {
      items.push({ path: '/merchant/staff', label: '员工管理' })
    }
    if (auth.canFinance) {
      items.push(
        { path: '/finance/settlements', label: '结算单' },
        { path: '/finance/withdrawals', label: '提现管理' },
        { path: '/finance/wallet', label: '商家钱包' },
        { path: '/finance/ledgers', label: '商家账本' },
        { path: '/finance/reconciliation', label: '对账记录' },
        { path: '/finance/reports', label: '财务报表' }
      )
    }
    return items
  }
  if (auth.role === 'ERP') {
    const items: MenuItem[] = [
      { path: '/erp/dashboard', label: '工作台' },
      { path: '/erp/inventory', label: '库存管理' },
      { path: '/erp/movements', label: '库存流水' },
      { path: '/erp/inbound', label: '入库记录' },
      { path: '/erp/outbound', label: '出库记录' },
      { path: '/erp/stocktake', label: '库存盘点' },
      { path: '/erp/purchase', label: '采购管理' },
      { path: '/erp/suppliers', label: '供应商' },
      { path: '/erp/warehouses', label: '仓库管理' },
      { path: '/erp/shipments', label: '发货管理' }
    ]
    if (auth.canFinance) {
      items.push(
        { path: '/finance/settlements', label: '结算单' },
        { path: '/finance/withdrawals', label: '提现管理' },
        { path: '/finance/wallet', label: '商家钱包' },
        { path: '/finance/ledgers', label: '商家账本' },
        { path: '/finance/reconciliation', label: '对账记录' },
        { path: '/finance/reports', label: '财务报表' }
      )
    }
    return items
  }
  return []
})

const roleLabel = computed(() => {
  if (auth.role === 'ADMIN') {
    return auth.isSuper ? '平台超级管理员' : '平台管理员'
  }
  if (auth.role === 'MERCHANT') {
    return `${auth.staff?.merchantName ?? '商家'} · ${auth.staff?.staffRole === 'OWNER' ? '店主' : '运营'}`
  }
  if (auth.role === 'ERP') {
    return `${auth.staff?.merchantName ?? '商家'} · ERP`
  }
  return ''
})

const currentTitle = computed(() => menus.value.find((m) => m.path === route.path)?.label ?? '管理后台')

async function logout() {
  await auth.logout()
  await router.replace('/login')
}
</script>

<style scoped>
.layout {
  height: 100vh;
}

.aside {
  background: #1e293b;
  color: #fff;
  overflow-y: auto;
}

.brand {
  font-size: 20px;
  font-weight: 700;
  padding: 18px 16px 6px;
}

.role-tag {
  padding: 0 16px 12px;
  font-size: 12px;
  color: #94a3b8;
}

.aside :deep(.el-menu) {
  border-right: none;
}

.header {
  background: #fff;
  border-bottom: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.header-title {
  font-size: 16px;
  font-weight: 600;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.user-name {
  color: var(--color-muted);
}

.main {
  padding: 16px;
  overflow-y: auto;
}
</style>
