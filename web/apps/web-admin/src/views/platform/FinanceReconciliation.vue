<template>
  <div class="page-card">
    <div class="toolbar">
      <el-date-picker v-model="runDate" type="date" value-format="YYYY-MM-DD" placeholder="对账批次日期（默认今天，全量核对当前数据）" />
      <el-button type="primary" @click="runReconciliation">手动重跑对账</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="bizDate" label="对账日期" width="130" />
      <el-table-column label="结果" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'MATCH' ? 'success' : 'danger'">{{ row.status === 'MATCH' ? '一致' : '不一致' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="itemCount" label="检查项数" width="100" />
      <el-table-column prop="mismatchCount" label="异常项数" width="100" />
      <el-table-column label="生成时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button size="small" @click="openDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="detailVisible" title="对账批次详情" width="900px">
      <template v-if="detail">
        <el-alert v-if="detail.status === 'MATCH'" type="success" :closable="false" title="全部检查项一致" style="margin-bottom: 10px" />
        <el-alert v-else type="error" :closable="false" :title="`存在 ${detail.mismatchCount} 个异常检查项`" style="margin-bottom: 10px" />
        <el-table :data="detail.items ?? []" border size="small" max-height="480">
          <el-table-column prop="checkType" label="检查类型" width="160" />
          <el-table-column prop="refKey" label="引用" width="180" />
          <el-table-column prop="expected" label="期望" width="160" />
          <el-table-column prop="actual" label="实际" width="160" />
          <el-table-column label="结果" width="90">
            <template #default="{ row }">
              <el-tag :type="row.status === 'MATCH' ? 'success' : 'danger'" size="small">{{ row.status === 'MATCH' ? '一致' : '异常' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="message" label="说明" min-width="140" />
        </el-table>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface BatchRow {
  id: number
  bizDate: string
  status: string
  itemCount: number
  mismatchCount: number
  createdAt: string
  items?: { id: number; checkType: string; refKey: string; expected: string; actual: string; status: string; message: string | null }[]
}

const list = ref<BatchRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const runDate = ref('')
const detailVisible = ref(false)
const detail = ref<BatchRow | null>(null)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<BatchRow>>('/admin/finance/reconciliation/batches', { params: { page: page.value, pageSize: 10 } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function runReconciliation() {
  try {
    const body = runDate.value ? { date: runDate.value } : {}
    const data = await http.post<BatchRow>('/admin/finance/reconciliation/run', body)
    ElMessage.success(data.status === 'MATCH' ? '对账完成：全部一致' : `对账完成：${data.mismatchCount} 项异常`)
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '对账失败')
  }
}

async function openDetail(row: BatchRow) {
  try {
    detail.value = await http.get<BatchRow>(`/admin/finance/reconciliation/batches/${row.id}`)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

onMounted(load)
</script>
