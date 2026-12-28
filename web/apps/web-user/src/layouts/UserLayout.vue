<template>
  <div class="shell">
    <header class="desktop-header">
      <div class="util-bar">
        <div class="wrap">
          <div>{{ siteName }} · 品质好物</div>
          <div class="util-links">
            <template v-if="auth.isLogin">
              <router-link to="/profile" class="user-link">你好，{{ auth.profile?.nickname || auth.profile?.loginName }}</router-link>
              <router-link to="/profile">个人中心</router-link>
              <button type="button" class="link-btn" @click="logout">退出</button>
            </template>
            <template v-else>
              <router-link :to="{ path: '/login', query: { redirect: route.fullPath } }" class="login">你好，请登录</router-link>
              <router-link :to="{ path: '/register', query: { redirect: route.fullPath } }" class="login">注册</router-link>
            </template>
            <span class="sep">|</span>
            <router-link to="/orders">我的订单</router-link>
            <router-link to="/cart">购物车</router-link>
            <router-link to="/coupon-center">领券中心</router-link>
            <router-link to="/merchant-apply">商家入驻</router-link>
          </div>
        </div>
      </div>
      <div class="header-main">
        <div class="wrap">
          <router-link to="/" class="logo">
            <span class="logo-mark">鲸</span>
            <span class="logo-text">鹿商城<small>JINGLU MALL</small></span>
          </router-link>
          <div class="search-wrap">
            <SearchSuggest v-model="keyword" @search="doSearch" />
          </div>
          <div class="header-actions">
            <router-link to="/orders" class="quick-link" title="我的订单">
              <AppIcon name="list" /><span class="ql-text">我的订单</span>
            </router-link>
            <router-link to="/favorites" class="quick-link" title="我的收藏">
              <AppIcon name="heart" /><span class="ql-text">我的收藏</span>
            </router-link>
            <router-link to="/cart" class="cart-btn">
              <AppIcon name="cart" /><span class="ql-text">购物车</span>
              <span v-if="cartCount" class="badge">{{ cartCount > 99 ? '99+' : cartCount }}</span>
            </router-link>
          </div>
        </div>
      </div>
      <div class="d-nav">
        <div class="wrap">
          <router-link to="/category" class="all-cat">全部商品分类<AppIcon name="grid" /></router-link>
          <nav class="d-nav-links">
            <router-link to="/" active-class="" exact-active-class="nav-active">首页</router-link>
            <router-link :to="{ path: '/', query: { focus: 'seckill' } }" active-class="" exact-active-class="">限时秒杀</router-link>
            <router-link to="/coupon-center" active-class="nav-active">领券中心</router-link>
            <router-link to="/search" active-class="nav-active">全部商品</router-link>
          </nav>
          <span class="nav-right">正品保障 · 极速退款</span>
        </div>
      </div>
    </header>

    <header class="mobile-header">
      <router-link to="/" class="m-logo">{{ siteName }}</router-link>
      <router-link to="/search" class="m-search"><AppIcon name="search" />搜索商品 / 品牌</router-link>
      <router-link to="/cart" class="m-ic-btn">
        <AppIcon name="cart" />
        <span v-if="cartCount" class="badge">{{ cartCount > 99 ? '99+' : cartCount }}</span>
      </router-link>
    </header>

    <main class="content">
      <router-view />
    </main>

    <nav v-if="showTabs" class="bottom-tabs">
      <router-link to="/" :class="{ active: route.path === '/' }">
        <AppIcon name="home" />首页
      </router-link>
      <router-link to="/category" :class="{ active: route.path.startsWith('/category') }">
        <AppIcon name="grid" />分类
      </router-link>
      <router-link to="/cart" :class="{ active: route.path.startsWith('/cart') }">
        <AppIcon name="cart" />购物车
        <span v-if="cartCount" class="badge">{{ cartCount > 99 ? '99+' : cartCount }}</span>
      </router-link>
      <router-link to="/profile" :class="{ active: isMyPath }">
        <AppIcon name="user" />我的
      </router-link>
    </nav>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useCartStore } from '@/stores/cart'
import AppIcon from '@/components/AppIcon.vue'
import SearchSuggest from '@/components/SearchSuggest.vue'
import { siteName } from '@/utils/brand'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const cart = useCartStore()
const keyword = ref('')
const cartCount = computed(() => cart.count)

const showTabs = computed(() => !route.path.startsWith('/product/') && !route.path.startsWith('/checkout'))
const isMyPath = computed(() => ['/profile', '/orders', '/wallet', '/coupons', '/favorites', '/after-sales', '/merchant-apply']
  .some((p) => route.path === p || route.path.startsWith(`${p}/`)))

function doSearch(kw: string) {
  router.push({ path: '/search', query: kw ? { keyword: kw } : {} })
}

async function logout() {
  await auth.logout()
  cart.reset()
  router.push('/')
}

watch(() => auth.isLogin, (login) => {
  if (!login) {
    cart.reset()
    return
  }
  if (!cart.loaded) {
    cart.load().catch(() => {
      // 购物车角标失败不影响页面
    })
  }
}, { immediate: true })
</script>

<style scoped>
.shell {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

.content {
  flex: 1;
  min-height: 0;
}

.wrap {
  width: 100%;
  max-width: var(--wrap);
  margin: 0 auto;
  padding: 0 16px;
}

.badge {
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  border-radius: 9px;
  background: var(--brand);
  color: var(--surface);
  font-size: 11px;
  font-weight: 600;
  line-height: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

/* ---------- desktop header ---------- */
.desktop-header {
  display: block;
}

.util-bar {
  background: var(--surface-subtle);
  border-bottom: 1px solid var(--color-border);
  font-size: var(--font-xs);
  color: var(--text-2);
}

.util-bar .wrap {
  height: 30px;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.util-links {
  display: flex;
  align-items: center;
  gap: 14px;
  white-space: nowrap;
}

.util-links a:hover,
.util-links .link-btn:hover {
  color: var(--brand);
}

.util-links .login,
.util-links .user-link {
  color: var(--brand);
}

.util-links .sep {
  color: var(--color-border-strong);
}

.link-btn {
  border: 0;
  padding: 0;
  background: transparent;
  color: inherit;
  font-size: inherit;
  cursor: pointer;
}

.header-main {
  background: var(--surface);
}

.header-main .wrap {
  display: flex;
  align-items: center;
  gap: 20px;
  padding-top: 14px;
  padding-bottom: 12px;
}

.logo {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.logo-mark {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  background: var(--brand);
  color: var(--surface);
  font-size: 21px;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
}

.logo-text {
  font-size: 23px;
  font-weight: 800;
  line-height: 1;
  letter-spacing: 0.5px;
  color: var(--brand);
}

.logo-text small {
  display: block;
  margin-top: 4px;
  font-size: 9.5px;
  font-weight: 400;
  letter-spacing: 2px;
  color: var(--color-muted);
}

.search-wrap {
  flex: 1;
  max-width: 600px;
  min-width: 0;
}

.header-actions {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.quick-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 38px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 3px;
  color: var(--text-2);
  font-size: var(--font-sm);
  white-space: nowrap;
}

.quick-link:hover {
  border-color: var(--color-border);
  color: var(--brand);
}

.quick-link .app-icon {
  font-size: 17px;
  color: var(--brand);
}

.cart-btn {
  position: relative;
  display: flex;
  align-items: center;
  gap: 7px;
  height: 38px;
  padding: 0 15px;
  border: 1px solid var(--color-border-strong);
  border-radius: 3px;
  background: var(--surface);
  color: var(--brand);
  font-size: var(--font-sm);
  white-space: nowrap;
}

.cart-btn:hover {
  border-color: var(--brand);
}

.cart-btn .badge {
  position: absolute;
  top: -6px;
  right: -6px;
}

.cart-btn .app-icon {
  font-size: 17px;
}

.d-nav {
  background: var(--brand);
  border-bottom: 1px solid var(--brand-dark);
}

.d-nav .wrap {
  display: flex;
  align-items: center;
  height: 40px;
}

.all-cat {
  width: 200px;
  height: 40px;
  flex-shrink: 0;
  padding: 0 14px;
  background: var(--brand-dark);
  color: var(--surface);
  font-size: var(--font-md);
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.d-nav-links {
  display: flex;
  align-items: stretch;
  height: 100%;
  gap: 28px;
  padding-left: 24px;
  font-size: var(--font-md);
  white-space: nowrap;
}

.d-nav-links a {
  display: flex;
  align-items: center;
  color: var(--surface);
  opacity: 0.92;
}

.d-nav-links a:hover,
.d-nav-links a.nav-active {
  opacity: 1;
  font-weight: 700;
  box-shadow: inset 0 -3px 0 var(--surface);
}

.nav-right {
  margin-left: auto;
  font-size: var(--font-xs);
  color: var(--surface);
  opacity: 0.82;
  white-space: nowrap;
}

/* ---------- mobile header & bottom tabs ---------- */
.mobile-header,
.bottom-tabs {
  display: none;
}

.mobile-header {
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  background: var(--brand);
  position: sticky;
  top: 0;
  z-index: 55;
}

.m-logo {
  color: var(--surface);
  font-size: 17px;
  font-weight: 800;
  letter-spacing: 0.5px;
  white-space: nowrap;
}

.m-search {
  flex: 1;
  min-width: 0;
  height: 31px;
  padding: 0 10px;
  border-radius: var(--radius-pill);
  background: var(--surface);
  color: var(--color-muted);
  font-size: var(--font-xs);
  display: flex;
  align-items: center;
  gap: 5px;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.m-logo,
.m-ic-btn {
  flex-shrink: 0;
}

.m-ic-btn {
  position: relative;
  width: 26px;
  height: 31px;
  color: var(--surface);
  display: flex;
  align-items: center;
  justify-content: center;
}

.m-ic-btn .app-icon {
  font-size: 21px;
}

.m-ic-btn .badge {
  position: absolute;
  top: -2px;
  right: -6px;
}

.bottom-tabs {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 60;
  height: calc(var(--tabbar-height) + env(safe-area-inset-bottom));
  padding-bottom: env(safe-area-inset-bottom);
  align-items: center;
  background: var(--surface);
  border-top: 1px solid var(--color-border);
}

.bottom-tabs a {
  position: relative;
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  font-size: 10.5px;
  color: var(--text-2);
}

.bottom-tabs a.active {
  color: var(--brand);
  font-weight: 600;
}

.bottom-tabs .app-icon {
  font-size: 21px;
}

.bottom-tabs .badge {
  position: absolute;
  top: 1px;
  left: calc(50% + 8px);
}

@media (max-width: 1023px) {
  .ql-text {
    display: none;
  }

  .quick-link {
    padding: 0 6px;
  }

  .cart-btn {
    padding: 0 10px;
  }
}

@media (max-width: 767px) {
  .desktop-header {
    display: none;
  }

  .mobile-header {
    display: flex;
  }

  .bottom-tabs {
    display: flex;
  }
}
</style>
