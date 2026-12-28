<template>
  <div class="auth-page">
    <div class="auth-box">
      <div class="auth-brand">
        <span class="logo-mark">鲸</span>
        <span class="logo-text">鹿商城<small>JINGLU MALL</small></span>
      </div>
      <el-card class="auth-card" shadow="never">
        <template #header>
          <div class="auth-title">登录{{ siteName }}</div>
        </template>
        <el-form :model="form" label-position="top" @submit.prevent="submit">
          <el-form-item label="账号">
            <el-input v-model="form.loginName" placeholder="手机号 / 登录名" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" type="password" show-password placeholder="密码" @keyup.enter="submit" />
          </el-form-item>
          <el-button type="primary" :loading="loading" style="width: 100%" @click="submit">登录</el-button>
          <div class="auth-links">
            <router-link :to="{ path: '/register', query: route.query.redirect ? { redirect: route.query.redirect } : {} }">没有账号？去注册</router-link>
            <router-link to="/">返回首页</router-link>
          </div>
        </el-form>
      </el-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError } from '@shop/shared'
import { useAuthStore } from '@/stores/auth'
import { siteName } from '@/utils/brand'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const form = reactive({ loginName: '', password: '' })

async function submit() {
  if (loading.value) {
    return
  }
  if (!form.loginName || !form.password) {
    ElMessage.warning('请输入账号和密码')
    return
  }
  loading.value = true
  try {
    await auth.login(form.loginName.trim(), form.password)
    ElMessage.success('登录成功')
    const raw = route.query.redirect
    const redirect = typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/'
    await router.replace(redirect)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.auth-page {
  min-height: 100vh;
  padding: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(160deg, var(--brand-soft), var(--color-bg));
}

.auth-box {
  width: 100%;
  max-width: 400px;
}

.auth-brand {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-bottom: 16px;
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
  font-size: 24px;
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

.auth-card {
  border: 0;
  border-radius: 12px;
  box-shadow: var(--shadow-card);
}

.auth-title {
  font-size: var(--font-lg);
  font-weight: 700;
  text-align: center;
}

.auth-links {
  display: flex;
  justify-content: space-between;
  margin-top: 12px;
  font-size: var(--font-xs);
  color: var(--brand);
}
</style>
