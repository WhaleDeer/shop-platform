import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { createTokenStore } from '@shop/shared'
import UserLayout from '@/layouts/UserLayout.vue'
import { useAuthStore } from '@/stores/auth'

const tokenStore = createTokenStore('shop_user_auth')

const routes: RouteRecordRaw[] = [
  { path: '/login', component: () => import('@/views/Login.vue'), meta: { public: true } },
  { path: '/register', component: () => import('@/views/Register.vue'), meta: { public: true } },
  {
    path: '/',
    component: UserLayout,
    children: [
      { path: '', component: () => import('@/views/Home.vue') },
      { path: 'category', component: () => import('@/views/CategoryIndex.vue') },
      { path: 'category/:id', component: () => import('@/views/ProductList.vue') },
      { path: 'search', component: () => import('@/views/ProductList.vue') },
      { path: 'product/:id', component: () => import('@/views/ProductDetail.vue') },
      { path: 'shop/:id', component: () => import('@/views/Shop.vue') },
      { path: 'cart', component: () => import('@/views/Cart.vue') },
      { path: 'checkout', component: () => import('@/views/Checkout.vue'), meta: { auth: true } },
      { path: 'orders', component: () => import('@/views/Orders.vue'), meta: { auth: true } },
      { path: 'orders/:orderNo', component: () => import('@/views/OrderDetail.vue'), meta: { auth: true } },
      { path: 'pay', component: () => import('@/views/Pay.vue'), meta: { auth: true } },
      { path: 'pay/:orderNo', component: () => import('@/views/Pay.vue'), meta: { auth: true } },
      { path: 'wallet', component: () => import('@/views/Wallet.vue'), meta: { auth: true } },
      { path: 'after-sales', component: () => import('@/views/AfterSales.vue'), meta: { auth: true } },
      { path: 'after-sales/:no', component: () => import('@/views/AfterSaleDetail.vue'), meta: { auth: true } },
      { path: 'coupons', component: () => import('@/views/Coupons.vue'), meta: { auth: true } },
      { path: 'coupon-center', component: () => import('@/views/CouponCenter.vue') },
      { path: 'favorites', component: () => import('@/views/Favorites.vue'), meta: { auth: true } },
      { path: 'profile', component: () => import('@/views/Profile.vue'), meta: { auth: true } },
      { path: 'merchant-apply', component: () => import('@/views/MerchantApply.vue'), meta: { auth: true } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory('/'),
  routes
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (tokenStore.get() && !auth.loaded) {
    await auth.fetchProfile()
  }
  if (to.meta.auth && !auth.isLogin) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  return true
})

export default router
