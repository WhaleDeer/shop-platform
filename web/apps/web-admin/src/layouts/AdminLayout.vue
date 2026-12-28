<template>
  <el-container class="layout" :style="themeVars">
    <el-aside width="216px" class="aside">
      <div class="brand-block">
        <div class="brand">{{ siteName }}</div>
        <div class="portal-badge">{{ portal.badge }}</div>
        <div class="role-line">{{ roleText }}</div>
      </div>
      <el-menu
        :default-active="activeMenu"
        router
        background-color="transparent"
        :text-color="portal.textColor"
        :active-text-color="portal.activeTextColor"
      >
        <el-menu-item-group v-for="group in portal.groups" :key="group.title" :title="group.title">
          <el-menu-item v-for="item in group.items" :key="item.path" :index="item.path">{{ item.label }}</el-menu-item>
        </el-menu-item-group>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <div class="header-left">
          <span class="portal-tag">{{ portal.badge }}</span>
          <span class="header-title">{{ currentTitle }}</span>
        </div>
        <div class="header-right">
          <span class="user-name">{{ auth.profile?.nickname }}（{{ auth.profile?.loginName }}）</span>
          <a class="store-link" :href="storefrontUrl" target="_blank" rel="noopener">商城前台</a>
          <el-button size="small" @click="logout">退出登录</el-button>
        </div>
      </el-header>
      <el-main class="main">
        <el-alert
          v-if="auth.role === 'MERCHANT' && auth.merchantFrozen"
          type="error"
          :closable="false"
          show-icon
          title="店铺已被平台冻结，商品、营销与店铺设置已停用，仅可处理订单、售后与财务"
          style="margin-bottom: 12px"
        />
        <el-alert
          v-else-if="auth.role === 'ERP' && auth.merchantFrozen"
          type="warning"
          :closable="false"
          show-icon
          title="店铺已被平台冻结：新建采购、库存调整、盘点与仓库设置已停用；采购审批、收货、发货与财务仍可继续"
          style="margin-bottom: 12px"
        />
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { siteName } from '@/utils/brand'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

interface MenuItem {
  path: string
  label: string
}

interface MenuGroup {
  title: string
  items: MenuItem[]
}

interface Portal {
  badge: string
  asideBackground: string
  textColor: string
  activeTextColor: string
  accentSoft: string
  accentStrong: string
  groups: MenuGroup[]
}

const STAFF_ROLE_LABEL: Record<string, string> = {
  OWNER: '店主',
  OPERATOR: '运营专员',
  WAREHOUSE: '仓库管理员',
  PURCHASER: '采购员',
  FINANCE: '财务专员'
}

const merchantFinanceGroup = (): MenuGroup => ({
  title: '商家财务',
  items: [
    { path: '/finance/settlements', label: '结算单' },
    { path: '/finance/withdrawals', label: '提现管理' },
    { path: '/finance/wallet', label: '商家钱包' },
    { path: '/finance/ledgers', label: '商家账本' },
    { path: '/finance/reports', label: '财务报表' }
  ]
})

const portal = computed<Portal>(() => {
  if (auth.role === 'ADMIN') {
    const systemItems: MenuItem[] = [
      { path: '/platform/reports', label: '平台报表' },
      { path: '/platform/audit-logs', label: '操作日志' }
    ]
    if (auth.isSuper) {
      systemItems.push({ path: '/platform/configs', label: '平台配置' })
      if (import.meta.env.DEV) {
        systemItems.push({ path: '/platform/dev-sms-codes', label: '短信验证码(开发)' })
      }
    }
    return {
      badge: '平台运营端',
      asideBackground: 'linear-gradient(180deg, #312e81 0%, #1e1b4b 100%)',
      textColor: '#c7d2fe',
      activeTextColor: '#ffffff',
      accentSoft: '#eef2ff',
      accentStrong: '#4338ca',
      groups: [
        {
          title: '总览',
          items: [{ path: '/platform/dashboard', label: '平台概览' }]
        },
        {
          title: '商户与商品',
          items: [
            { path: '/platform/merchants', label: '商家管理' },
            { path: '/platform/categories', label: '类目管理' },
            { path: '/platform/seckills', label: '秒杀审核' },
            { path: '/platform/users', label: '用户管理' }
          ]
        },
        {
          title: '营销与交易',
          items: [
            { path: '/platform/coupons', label: '平台券' },
            { path: '/platform/orders', label: '平台订单' }
          ]
        },
        {
          title: '财务与风控',
          items: [
            { path: '/platform/finance/settlements', label: '结算管理' },
            { path: '/platform/finance/withdrawals', label: '提现审核' },
            { path: '/platform/finance/reconciliation', label: '对账管理' },
            { path: '/platform/finance/sim-trades', label: '模拟交易' }
          ]
        },
        {
          title: '数据与系统',
          items: systemItems
        }
      ]
    }
  }
  if (auth.role === 'MERCHANT') {
    if (auth.merchantFrozen) {
      const frozenGroups: MenuGroup[] = [
        {
          title: '经营',
          items: [{ path: '/merchant/dashboard', label: '商家概览' }]
        },
        {
          title: '订单与服务',
          items: [
            { path: '/merchant/orders', label: '订单管理' },
            { path: '/merchant/after-sales', label: '售后管理' },
            { path: '/merchant/reviews', label: '评价管理' }
          ]
        }
      ]
      if (auth.canFinance) {
        frozenGroups.push(merchantFinanceGroup())
      }
      return {
        badge: '商家中心',
        asideBackground: 'linear-gradient(180deg, #065f46 0%, #022c22 100%)',
        textColor: '#a7f3d0',
        activeTextColor: '#ffffff',
        accentSoft: '#ecfdf5',
        accentStrong: '#047857',
        groups: frozenGroups
      }
    }
    const shopItems: MenuItem[] = [
      { path: '/merchant/shop', label: '店铺设置' },
      { path: '/merchant/products', label: '商品管理' }
    ]
    if (auth.staff?.staffRole === 'OWNER') {
      shopItems.push({ path: '/merchant/staff', label: '员工管理' })
    }
    const groups: MenuGroup[] = [
      {
        title: '经营',
        items: [{ path: '/merchant/dashboard', label: '商家概览' }]
      },
      { title: '店铺与商品', items: shopItems },
      {
        title: '营销活动',
        items: [
          { path: '/merchant/coupons', label: '优惠券' },
          { path: '/merchant/promotions', label: '满减活动' },
          { path: '/merchant/seckills', label: '秒杀活动' }
        ]
      },
      {
        title: '订单与服务',
        items: [
          { path: '/merchant/orders', label: '订单管理' },
          { path: '/merchant/after-sales', label: '售后管理' },
          { path: '/merchant/reviews', label: '评价管理' }
        ]
      }
    ]
    if (auth.canFinance) {
      groups.push(merchantFinanceGroup())
    }
    return {
      badge: '商家中心',
      asideBackground: 'linear-gradient(180deg, #065f46 0%, #022c22 100%)',
      textColor: '#a7f3d0',
      activeTextColor: '#ffffff',
      accentSoft: '#ecfdf5',
      accentStrong: '#047857',
      groups
    }
  }
  if (auth.role === 'ERP') {
    const role = auth.staff?.staffRole ?? ''
    const groups: MenuGroup[] = [
      { title: '概览', items: [{ path: '/erp/dashboard', label: '仓储概览' }] }
    ]
    let badge = 'ERP 端'
    if (role === 'WAREHOUSE') {
      badge = 'ERP 仓管端'
      groups.push(
        {
          title: '仓储作业',
          items: [
            { path: '/erp/inventory', label: '库存管理' },
            { path: '/erp/movements', label: '库存流水' },
            { path: '/erp/inbound', label: '入库记录' },
            { path: '/erp/outbound', label: '出库记录' },
            { path: '/erp/stocktake', label: '库存盘点' },
            { path: '/erp/shipments', label: '发货管理' }
          ]
        },
        {
          title: '采购收货',
          items: [{ path: '/erp/purchase', label: '采购管理' }]
        },
        {
          title: '基础设置',
          items: [{ path: '/erp/warehouses', label: '仓库管理' }]
        }
      )
    } else if (role === 'PURCHASER') {
      badge = 'ERP 采购端'
      groups.push(
        {
          title: '采购管理',
          items: [
            { path: '/erp/purchase', label: '采购管理' },
            { path: '/erp/suppliers', label: '供应商' }
          ]
        },
        {
          title: '库存查看',
          items: [
            { path: '/erp/inventory', label: '库存管理' },
            { path: '/erp/movements', label: '库存流水' }
          ]
        }
      )
    } else if (role === 'FINANCE') {
      badge = 'ERP 财务端'
      groups.push(
        {
          title: '采购审批',
          items: [{ path: '/erp/purchase', label: '采购管理' }]
        },
        merchantFinanceGroup()
      )
    }
    return {
      badge,
      asideBackground: 'linear-gradient(180deg, #0c4a6e 0%, #082f49 100%)',
      textColor: '#bae6fd',
      activeTextColor: '#ffffff',
      accentSoft: '#e0f2fe',
      accentStrong: '#0369a1',
      groups
    }
  }
  return {
    badge: '',
    asideBackground: '#1e293b',
    textColor: '#cbd5e1',
    activeTextColor: '#ffffff',
    accentSoft: '#f1f5f9',
    accentStrong: '#334155',
    groups: []
  }
})

const themeVars = computed(() => ({
  '--aside-bg': portal.value.asideBackground,
  '--accent-soft': portal.value.accentSoft,
  '--accent-strong': portal.value.accentStrong
}))

const roleText = computed(() => {
  if (auth.role === 'ADMIN') {
    return `鲸鹿平台 · ${auth.isSuper ? '超级管理员' : '平台管理员'}`
  }
  const shop = auth.staff?.merchantName ?? '商家'
  const staffLabel = STAFF_ROLE_LABEL[auth.staff?.staffRole ?? ''] ?? ''
  return `${shop} · ${staffLabel}`
})

const allItems = computed(() => portal.value.groups.flatMap((g) => g.items))

const activeMenu = computed(() => {
  const path = route.path
  const exact = allItems.value.find((m) => m.path === path)
  if (exact) {
    return exact.path
  }
  const prefixes = allItems.value.filter((m) => path.startsWith(`${m.path}/`))
  prefixes.sort((a, b) => b.path.length - a.path.length)
  return prefixes[0]?.path ?? path
})

const currentTitle = computed(() => allItems.value.find((m) => m.path === activeMenu.value)?.label ?? '管理后台')

const storefrontUrl = computed(() => `${window.location.origin}/`)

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
  background: var(--aside-bg);
  color: #fff;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
}

.brand-block {
  padding: 18px 16px 8px;
}

.brand {
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 1px;
}

.portal-badge {
  display: inline-block;
  margin-top: 10px;
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: var(--accent-strong);
  background: var(--accent-soft);
}

.role-line {
  margin-top: 8px;
  font-size: 12px;
  line-height: 1.5;
  color: rgba(255, 255, 255, 0.72);
}

.aside :deep(.el-menu) {
  border-right: none;
  padding: 0 8px 16px;
}

.aside :deep(.el-menu-item-group__title) {
  padding: 14px 12px 4px;
  font-size: 11px;
  letter-spacing: 0.08em;
  color: rgba(255, 255, 255, 0.45);
}

.aside :deep(.el-menu-item) {
  height: 40px;
  line-height: 40px;
  border-radius: 8px;
  margin: 2px 0;
  font-size: 13px;
}

.aside :deep(.el-menu-item:hover) {
  background: rgba(255, 255, 255, 0.1);
}

.aside :deep(.el-menu-item.is-active) {
  background: rgba(255, 255, 255, 0.18);
  font-weight: 600;
  box-shadow: inset 3px 0 0 var(--accent-soft);
}

.header {
  background: #fff;
  border-bottom: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.portal-tag {
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: var(--accent-strong);
  background: var(--accent-soft);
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

.store-link {
  font-size: 13px;
  color: var(--accent-strong);
}

.main {
  padding: 16px;
  overflow-y: auto;
}
</style>
