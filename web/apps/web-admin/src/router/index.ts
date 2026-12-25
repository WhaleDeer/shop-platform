import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { createTokenStore } from '@shop/shared'
import AdminLayout from '@/layouts/AdminLayout.vue'
import { useAuthStore } from '@/stores/auth'

const tokenStore = createTokenStore('shop_admin_auth')

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/Login.vue'),
    meta: { public: true }
  },
  {
    path: '/',
    component: AdminLayout,
    children: [
      { path: '', name: 'home', component: () => import('@/views/RedirectHome.vue') },
      // 商家端
      { path: 'merchant/dashboard', component: () => import('@/views/merchant/Dashboard.vue'), meta: { roles: ['MERCHANT'] } },
      { path: 'merchant/shop', component: () => import('@/views/merchant/Shop.vue'), meta: { roles: ['MERCHANT'] } },
      { path: 'merchant/staff', component: () => import('@/views/merchant/Staff.vue'), meta: { roles: ['MERCHANT'], owner: true } },
      { path: 'merchant/products', component: () => import('@/views/merchant/Products.vue'), meta: { roles: ['MERCHANT'] } },
      { path: 'merchant/products/new', component: () => import('@/views/merchant/ProductEdit.vue'), meta: { roles: ['MERCHANT'] } },
      { path: 'merchant/products/:id', component: () => import('@/views/merchant/ProductEdit.vue'), meta: { roles: ['MERCHANT'] } },
      { path: 'merchant/coupons', component: () => import('@/views/merchant/Coupons.vue'), meta: { roles: ['MERCHANT'] } },
      { path: 'merchant/promotions', component: () => import('@/views/merchant/Promotions.vue'), meta: { roles: ['MERCHANT'] } },
      { path: 'merchant/seckills', component: () => import('@/views/merchant/Seckills.vue'), meta: { roles: ['MERCHANT'] } },
      // ERP
      { path: 'erp/dashboard', component: () => import('@/views/erp/Dashboard.vue'), meta: { roles: ['ERP'] } },
      { path: 'erp/inventory', component: () => import('@/views/erp/Inventory.vue'), meta: { roles: ['ERP'] } },
      { path: 'erp/movements', component: () => import('@/views/erp/Movements.vue'), meta: { roles: ['ERP'] } },
      {
        path: 'erp/inbound',
        component: () => import('@/views/erp/Movements.vue'),
        meta: { roles: ['ERP'], types: ['PURCHASE_IN', 'OTHER_IN', 'RETURN_IN'], defaultType: 'PURCHASE_IN' }
      },
      {
        path: 'erp/outbound',
        component: () => import('@/views/erp/Movements.vue'),
        meta: { roles: ['ERP'], types: ['SALE_OUT', 'OTHER_OUT'], defaultType: 'SALE_OUT' }
      },
      { path: 'erp/stocktake', component: () => import('@/views/erp/Stocktakes.vue'), meta: { roles: ['ERP'] } },
      { path: 'erp/purchase', component: () => import('@/views/erp/Purchases.vue'), meta: { roles: ['ERP'] } },
      { path: 'erp/suppliers', component: () => import('@/views/erp/Suppliers.vue'), meta: { roles: ['ERP'] } },
      { path: 'erp/warehouses', component: () => import('@/views/erp/Warehouses.vue'), meta: { roles: ['ERP'] } },
      { path: 'erp/shipments', component: () => import('@/views/erp/Shipments.vue'), meta: { roles: ['ERP'] } },
      // 财务（OWNER 或 ERP FINANCE）
      { path: 'finance/reports', component: () => import('@/views/finance/Reports.vue'), meta: { roles: ['MERCHANT', 'ERP'], finance: true } },
      // 平台管理
      { path: 'platform/dashboard', component: () => import('@/views/platform/Dashboard.vue'), meta: { roles: ['ADMIN'] } },
      { path: 'platform/users', component: () => import('@/views/platform/Users.vue'), meta: { roles: ['ADMIN'] } },
      { path: 'platform/merchants', component: () => import('@/views/platform/Merchants.vue'), meta: { roles: ['ADMIN'] } },
      { path: 'platform/categories', component: () => import('@/views/platform/Categories.vue'), meta: { roles: ['ADMIN'] } },
      { path: 'platform/coupons', component: () => import('@/views/platform/Coupons.vue'), meta: { roles: ['ADMIN'] } },
      { path: 'platform/seckills', component: () => import('@/views/platform/Seckills.vue'), meta: { roles: ['ADMIN'] } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory('/admin/'),
  routes
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (to.meta.public) {
    if (to.path === '/login' && tokenStore.get()) {
      try {
        await auth.fetchProfile()
        if (auth.role) {
          return auth.homePath
        }
      } catch {
        // 令牌无效，停留登录页
      }
    }
    return true
  }
  if (!tokenStore.get()) {
    return '/login'
  }
  try {
    await auth.fetchProfile()
  } catch {
    return '/login'
  }
  if (!auth.role) {
    return '/login'
  }
  const roles = to.meta.roles as string[] | undefined
  if (roles && !roles.includes(auth.role)) {
    return auth.homePath
  }
  if (to.meta.owner && auth.staff?.staffRole !== 'OWNER') {
    return auth.homePath
  }
  if (to.meta.finance && !auth.canFinance) {
    return auth.homePath
  }
  return true
})

export default router
