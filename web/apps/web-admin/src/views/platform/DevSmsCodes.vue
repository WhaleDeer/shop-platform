<template>
  <div class="page-card">
    <el-alert
      type="info"
      :closable="false"
      title="开发模式：这里显示最近 50 条短信验证码，仅用于本地联调注册流程；生产环境自动关闭。"
      style="margin-bottom: 12px"
    />
    <div class="toolbar">
      <el-button type="primary" @click="load">刷新</el-button>
      <span class="muted">每 5 秒自动刷新</span>
    </div>
    <el-table :data="list" v-loading="loading" border empty-text="暂无验证码记录，先去用户端「注册」页获取验证码">
      <el-table-column prop="phone" label="手机号" width="140" />
      <el-table-column label="场景" width="110">
        <template #default="{ row }">{{ row.scene === 'REGISTER' ? '注册' : '重置密码' }}</template>
      </el-table-column>
      <el-table-column label="验证码" width="120">
        <template #default="{ row }">
          <span class="code">{{ row.code }}</span>
        </template>
      </el-table-column>
      <el-table-column label="发送时间" width="170">
        <template #default="{ row }">{{ formatTime(new Date(row.sentAt).toISOString()) }}</template>
      </el-table-column>
      <el-table-column label="有效期至" width="170">
        <template #default="{ row }">{{ formatTime(new Date(row.expireAt).toISOString()) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag v-if="row.usable" type="success">可用</el-tag>
          <el-tag v-else type="info">已使用/过期</el-tag>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatTime } from '@shop/shared'
import { http } from '@/api/http'

interface SmsRow {
  phone: string
  scene: string
  code: string
  sentAt: number
  expireAt: number
  usable: boolean
}

const list = ref<SmsRow[]>([])
const loading = ref(false)
let timer: ReturnType<typeof setInterval> | null = null

async function load(silent = false) {
  if (!silent) {
    loading.value = true
  }
  try {
    list.value = await http.get<SmsRow[]>('/admin/dev/sms-codes')
  } catch (e) {
    if (!silent) {
      ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
    }
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  load()
  timer = setInterval(() => load(true), 5000)
})

onUnmounted(() => {
  if (timer) {
    clearInterval(timer)
  }
})
</script>

<style scoped>
.code {
  font-family: Consolas, Menlo, monospace;
  font-size: 16px;
  font-weight: 700;
  letter-spacing: 2px;
  color: var(--color-primary);
}
</style>
