<template>
  <div class="page-card">
    <div class="toolbar">
      <el-date-picker v-model="runDate" type="date" value-format="YYYY-MM-DD" :disabled-date="disableTodayAndFuture" placeholder="补跑日期（默认昨天）" />
      <el-button type="primary" @click="runSettlements">补跑结算</el-button>
      <span style="color: var(--color-muted); font-size: 12px">仅可补跑已结束的自然日（不含今天及未来）</span>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="settleNo" label="结算单号" width="200" />
      <el-table-column prop="shopName" label="商家" width="120" />
      <el-table-column prop="periodEnd" label="账期截止" width="110" />
      <el-table-column label="销售额" width="110">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.grossAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="佣金" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.commissionAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="退款" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.refundAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="净额" width="110">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.netAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'PAID' ? 'success' : row.status === 'CONFIRMED' ? 'primary' : 'warning'">{{ SETTLEMENT_STATUS[row.status] ?? row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="180">
        <template #default="{ row }">
          <el-button v-if="row.status === 'PENDING'" size="small" type="primary" @click="confirm(row)">确认</el-button>
          <el-button v-if="row.status === 'CONFIRMED'" size="small" type="success" @click="pay(row)">打款</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, SETTLEMENT_STATUS, formatMoney, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface SettlementRow {
  id: number
  settleNo: string
  shopName: string
  periodEnd: string
  grossAmount: string
  commissionAmount: string
  refundAmount: string
  netAmount: string
  status: string
}

const list = ref<SettlementRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
function formatLocalDate(d: Date) {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

const yesterdayDate = new Date()
yesterdayDate.setDate(yesterdayDate.getDate() - 1)
const runDate = ref<string>(formatLocalDate(yesterdayDate))

function disableTodayAndFuture(date: Date) {
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return date.getTime() >= today.getTime()
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<SettlementRow>>('/admin/finance/settlements', { params: { page: page.value, pageSize: 10 } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function runSettlements() {
  try {
    const params = runDate.value ? { date: runDate.value } : {}
    const data = await http.post<{ createdCount: number }>('/admin/finance/settlements/run', null, { params })
    ElMessage.success(`补跑完成，生成 ${data.createdCount} 张结算单`)
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '补跑失败')
  }
}

async function confirm(row: SettlementRow) {
  try {
    await ElMessageBox.confirm(`确认结算单 ${row.settleNo}？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/admin/finance/settlements/${row.id}/confirm`)
    ElMessage.success('已确认')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function pay(row: SettlementRow) {
  try {
    await ElMessageBox.confirm(`确认向 ${row.shopName} 打款 ${formatMoney(row.netAmount)}？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/admin/finance/settlements/${row.id}/pay`)
    ElMessage.success('已打款')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
