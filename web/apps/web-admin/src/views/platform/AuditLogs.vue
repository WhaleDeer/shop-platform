<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.module" placeholder="模块" style="width: 130px" clearable @keyup.enter="search" />
      <el-input v-model="query.keyword" placeholder="操作人 / 动作 / 详情" style="width: 200px" clearable @keyup.enter="search" />
      <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" />
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column prop="actorName" label="操作人" width="110" />
      <el-table-column prop="module" label="模块" width="110" />
      <el-table-column prop="action" label="动作" width="140" />
      <el-table-column prop="ip" label="IP" width="130" />
      <el-table-column label="详情" min-width="260">
        <template #default="{ row }">
          <span class="detail">{{ JSON.stringify(row.detail) }}</span>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="query.page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface AuditRow {
  id: number
  actorName: string | null
  module: string
  action: string
  ip: string | null
  detail: unknown
  createdAt: string
}

const list = ref<AuditRow[]>([])
const total = ref(0)
const loading = ref(false)
const range = ref<[string, string] | null>(null)
const query = reactive({ module: '', keyword: '', page: 1, pageSize: 10 })

async function load() {
  loading.value = true
  try {
    const params: Record<string, string | number> = { page: query.page, pageSize: query.pageSize }
    if (query.module) params.module = query.module
    if (query.keyword) params.keyword = query.keyword
    if (range.value) {
      params.start = range.value[0]
      params.end = range.value[1]
    }
    const data = await http.get<PageResult<AuditRow>>('/admin/audit-logs', { params })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

onMounted(load)
</script>

<style scoped>
.detail {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--color-muted);
}
</style>
