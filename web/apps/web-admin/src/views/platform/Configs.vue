<template>
  <div class="page-card">
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="key" label="配置键" width="200" />
      <el-table-column label="配置值" width="200">
        <template #default="{ row }">
          <el-input v-model="row.value" :disabled="!auth.isSuper" size="small" />
        </template>
      </el-table-column>
      <el-table-column prop="description" label="说明" min-width="180" />
      <el-table-column label="更新时间" width="170">
        <template #default="{ row }">{{ formatTime(row.updatedAt) }}</template>
      </el-table-column>
    </el-table>
    <div v-if="auth.isSuper" class="toolbar" style="margin-top: 12px">
      <el-button type="primary" :loading="saving" @click="save">保存配置</el-button>
    </div>
    <el-alert v-else type="info" :closable="false" title="仅超级管理员可修改平台配置" style="margin-top: 12px" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatTime } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface ConfigRow {
  id: number
  key: string
  value: string
  description: string | null
  updatedAt: string
}

const auth = useAuthStore()
const list = ref<ConfigRow[]>([])
const loading = ref(false)
const saving = ref(false)

async function load() {
  loading.value = true
  try {
    list.value = await http.get<ConfigRow[]>('/admin/configs')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    const items = list.value.map((c) => ({ key: c.key, value: c.value }))
    list.value = await http.put<ConfigRow[]>('/admin/configs', { items })
    ElMessage.success('配置已保存')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>
