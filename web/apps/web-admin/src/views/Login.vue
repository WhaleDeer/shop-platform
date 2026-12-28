<template>
  <div class="login-page">
    <div class="login-card">
      <div class="brand">
        <div class="brand-name">{{ siteName }}</div>
        <div class="brand-sub">管理后台</div>
      </div>
      <el-form :model="form" label-position="top" @submit.prevent="submit">
        <el-form-item label="账号">
          <el-input v-model="form.loginName" placeholder="请输入账号" autocomplete="username" size="large" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="请输入密码"
            show-password
            autocomplete="current-password"
            size="large"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-button type="primary" size="large" :loading="loading" class="submit-btn" @click="submit">登 录</el-button>
        <div class="hint">平台管理员、商家及员工使用各自账号登录，系统自动进入对应工作台</div>
      </el-form>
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
    const profile = await auth.login(form.loginName.trim(), form.password)
    if (!auth.role) {
      if (profile.merchantStatus === 'PENDING') {
        ElMessage.warning('商家入驻申请正在审核中，请等待平台审核通过后再登录')
      } else if (profile.merchantStatus === 'REJECTED') {
        ElMessage.error('商家入驻申请已被拒绝，请联系平台了解原因并重新提交')
      } else {
        ElMessage.error('该账号没有后台访问权限')
      }
      await auth.logout()
      return
    }
    const raw = route.query.redirect
    const redirect = typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') && !raw.startsWith('/login')
      ? raw
      : auth.homePath
    await router.replace(redirect)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  background: linear-gradient(160deg, #eef2ff 0%, #f8fafc 55%, #e0f2fe 100%);
}

.login-card {
  width: 380px;
  max-width: 100%;
  background: #fff;
  border: 1px solid var(--color-border);
  border-radius: 14px;
  padding: 32px 30px 26px;
  box-shadow: 0 18px 40px rgba(15, 23, 42, 0.08);
}

.brand {
  text-align: center;
  margin-bottom: 22px;
}

.brand-name {
  font-size: 24px;
  font-weight: 700;
  letter-spacing: 2px;
  color: #1e293b;
}

.brand-sub {
  margin-top: 4px;
  font-size: 13px;
  letter-spacing: 4px;
  color: var(--color-muted);
}

.submit-btn {
  width: 100%;
  margin-top: 4px;
}

.hint {
  margin-top: 14px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--color-muted);
  text-align: center;
}
</style>
