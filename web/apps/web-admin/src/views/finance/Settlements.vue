<template>
  <div class="page-card">
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="settleNo" label="结算单号" width="200" />
      <el-table-column prop="periodEnd" label="账期截止" width="120" />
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
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button size="small" @click="openDetail(row)">明细</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="detailVisible" title="结算明细" width="680px">
      <el-table v-if="detail" :data="detail.ledgers ?? []" border>
        <el-table-column label="类型" width="110">
          <template #default="{ row }">{{ LEDGER_TYPE[row.type] ?? row.type }}</template>
        </el-table-column>
        <el-table-column label="金额" width="110">
          <template #default="{ row }"><span class="money">{{ formatMoney(row.amount) }}</span></template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="180" />
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, LEDGER_TYPE, SETTLEMENT_STATUS, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface SettlementRow {
  id: number
  settleNo: string
  periodEnd: string
  grossAmount: string
  commissionAmount: string
  refundAmount: string
  netAmount: string
  status: string
  ledgers?: { id: number; type: string; amount: string; remark: string | null; createdAt: string }[]
}

const list = ref<SettlementRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const detailVisible = ref(false)
const detail = ref<SettlementRow | null>(null)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<SettlementRow>>('/finance/settlements', { params: { page: page.value, pageSize: 10 } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function openDetail(row: SettlementRow) {
  try {
    detail.value = await http.get<SettlementRow>(`/finance/settlements/${row.id}`)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

onMounted(load)
</script>
