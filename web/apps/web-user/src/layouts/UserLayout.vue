<template>
  <div class="shell">
    <header class="topbar">
      <div class="topbar-inner">
        <router-link to="/" class="logo">鲸鹿商城</router-link>
        <div class="search-box">
          <el-input v-model="keyword" placeholder="搜索商品" clearable @keyup.enter="doSearch">
            <template #append>
              <el-button @click="doSearch">搜索</el-button>
            </template>
          </el-input>
        </div>
        <nav class="desktop-nav">
          <router-link to="/">首页</router-link>
          <router-link to="/category">分类</router-link>
          <router-link to="/?focus=seckill">秒杀</router-link>
          <router-link to="/coupon-center">领券中心</router-link>
          <router-link to="/cart">购物车</router-link>
          <router-link to="/profile">我的</router-link>
          <el-button v-if="auth.isLogin" size="small" @click="logout">退出</el-button>
          <router-link v-else to="/login" class="login-link">登录</router-link>
        </nav>
      </div>
    </header>

    <main class="content">
      <router-view />
    </main>

    <nav class="bottom-tabs">
      <router-link to="/" :class="{ active: route.path === '/' }">首页</router-link>
      <router-link to="/category" :class="{ active: route.path.startsWith('/category') }">分类</router-link>
      <router-link to="/cart" :class="{ active: route.path.startsWith('/cart') }">购物车</router-link>
      <router-link to="/profile" :class="{ active: route.path.startsWith('/profile') }">我的</router-link>
    </nav>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const keyword = ref('')

function doSearch() {
  const kw = keyword.value.trim()
  router.push({ path: '/search', query: kw ? { keyword: kw } : {} })
}

async function logout() {
  await auth.logout()
  router.push('/')
}
</script>

<style scoped>
.topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  background: #fff;
  border-bottom: 1px solid var(--color-border);
}

.topbar-inner {
  max-width: 1120px;
  margin: 0 auto;
  padding: 10px 12px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.logo {
  font-size: 18px;
  font-weight: 700;
  color: var(--color-primary);
  white-space: nowrap;
}

.search-box {
  flex: 1;
  min-width: 150px;
}

.desktop-nav {
  display: none;
  align-items: center;
  gap: 14px;
  font-size: 14px;
}

.desktop-nav a {
  color: var(--color-text);
}

.desktop-nav a.router-link-active {
  color: var(--color-primary);
  font-weight: 600;
}

.login-link {
  color: var(--color-primary);
}

.content {
  min-height: calc(100vh - 120px);
}

.bottom-tabs {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  background: #fff;
  border-top: 1px solid var(--color-border);
  z-index: 30;
}

.bottom-tabs a {
  flex: 1;
  text-align: center;
  padding: 12px 0;
  font-size: 14px;
  color: var(--color-muted);
}

.bottom-tabs a.active {
  color: var(--color-primary);
  font-weight: 600;
}

@media (min-width: 768px) {
  .desktop-nav {
    display: flex;
  }

  .bottom-tabs {
    display: none;
  }
}
</style>
