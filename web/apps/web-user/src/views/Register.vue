<template>
  <div class="auth-page">
    <div class="auth-box">
      <div class="auth-brand">
        <span class="logo-mark">鲸</span>
        <span class="logo-text">鹿商城<small>JINGLU MALL</small></span>
      </div>
      <el-card class="auth-card" shadow="never">
        <template #header>
          <div class="auth-title">注册{{ siteName }}</div>
        </template>
        <el-form :model="form" label-position="top">
          <el-form-item label="手机号">
            <el-input v-model="form.phone" placeholder="11 位手机号" maxlength="11" />
          </el-form-item>
          <el-form-item label="验证码">
            <div class="code-row">
              <el-input v-model="form.code" placeholder="6 位验证码" />
              <el-button :disabled="cooldown > 0" @click="sendCode">{{ cooldown > 0 ? `${cooldown}s` : '获取验证码' }}</el-button>
            </div>
            <div v-if="devCode" class="dev-code">开发模式验证码：{{ devCode }}（已自动填入）</div>
          </el-form-item>
          <el-form-item label="昵称">
            <el-input v-model="form.nickname" placeholder="选填" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" type="password" show-password placeholder="至少 8 位，含字母和数字" />
          </el-form-item>
          <el-button type="primary" :loading="loading" style="width: 100%" @click="submit">注册</el-button>
          <div class="auth-links">
            <router-link :to="{ path: '/login', query: route.query.redirect ? { redirect: route.query.redirect } : {} }">已有账号？去登录</router-link>
            <router-link to="/">返回首页</router-link>
          </div>
        </el-form>
      </el-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onUnmounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { siteName } from '@/utils/brand'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const devCode = ref('')
const cooldown = ref(0)
let timer: ReturnType<typeof setInterval> | null = null
const form = reactive({ phone: '', code: '', nickname: '', password: '' })

async function sendCode() {
  if (!/^1\d{10}$/.test(form.phone)) {
    ElMessage.warning('请输入正确的手机号')
    return
  }
  try {
    const data = await http.post<{ sent: boolean; devCode?: string }>('/auth/sms-code', { phone: form.phone, scene: 'REGISTER' })
    if (data.devCode) {
      devCode.value = data.devCode
      form.code = data.devCode
    }
    ElMessage.success('验证码已发送')
    cooldown.value = 60
    timer = setInterval(() => {
      cooldown.value -= 1
      if (cooldown.value <= 0 && timer) {
        clearInterval(timer)
        timer = null
      }
    }, 1000)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '发送失败')
  }
}

async function submit() {
  if (!form.phone || !form.code || !form.password) {
    ElMessage.warning('请填写完整信息')
    return
  }
  loading.value = true
  try {
    await auth.register({ phone: form.phone, code: form.code, password: form.password, nickname: form.nickname || undefined })
    ElMessage.success('注册成功')
    const raw = route.query.redirect
    const redirect = typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/'
    await router.replace(redirect)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '注册失败')
  } finally {
    loading.value = false
  }
}

onUnmounted(() => {
  if (timer) {
    clearInterval(timer)
  }
})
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

.code-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

.dev-code {
  margin-top: 6px;
  font-size: var(--font-xs);
  color: var(--color-success);
}

.auth-links {
  display: flex;
  justify-content: space-between;
  margin-top: 12px;
  font-size: var(--font-xs);
  color: var(--brand);
}
</style>
