<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="status" placeholder="全部状态" clearable style="width: 140px" @change="search">
        <el-option v-for="(label, key) in WITHDRAWAL_STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="withdrawNo" label="提现单号" width="200" />
      <el-table-column prop="shopName" label="商家" width="120" />
      <el-table-column label="金额" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.amount) }}</span></template>
      </el-table-column>
      <el-table-column prop="bankName" label="银行" width="110" />
      <el-table-column prop="accountName" label="户名" width="100" />
      <el-table-column prop="accountNo" label="账号（掩码）" width="170" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'PAID' ? 'success' : row.status === 'REJECTED' ? 'danger' : 'warning'">{{ WITHDRAWAL_STATUS[row.status] ?? row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170">
        <template #default="{ row }">
          <template v-if="row.status === 'APPLYING'">
            <el-button size="small" type="success" :loading="actingId === row.id" :disabled="actingId !== null" @click="approve(row)">通过</el-button>
            <el-button size="small" type="danger" :disabled="actingId !== null" @click="reject(row)">拒绝</el-button>
          </template>
          <span v-else-if="row.rejectReason">{{ row.rejectReason }}</span>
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
import { ApiError, WITHDRAWAL_STATUS, formatMoney, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface WithdrawalRow {
  id: number
  withdrawNo: string
  shopName: string
  amount: string
  bankName: string
  accountName: string
  accountNo: string
  status: string
  rejectReason: string | null
}

const list = ref<WithdrawalRow[]>([])
const total = ref(0)
const page = ref(1)
const status = ref('')
const loading = ref(false)
const actingId = ref<number | null>(null)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<WithdrawalRow>>('/admin/finance/withdrawals', { params: { page: page.value, pageSize: 10, status: status.value || undefined } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

async function approve(row: WithdrawalRow) {
  if (actingId.value !== null) {
    return
  }
  try {
    await ElMessageBox.confirm(`确认打款 ${formatMoney(row.amount)} 给 ${row.shopName}？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  actingId.value = row.id
  try {
    await http.post(`/admin/finance/withdrawals/${row.id}/approve`)
    ElMessage.success('已打款')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  } finally {
    actingId.value = null
  }
}

async function reject(row: WithdrawalRow) {
  if (actingId.value !== null) {
    return
  }
  let reason = ''
  try {
    const res = await ElMessageBox.prompt('请输入拒绝原因', '拒绝提现', { inputPattern: /\S+/, inputErrorMessage: '原因不能为空' })
    reason = res.value
  } catch {
    return
  }
  actingId.value = row.id
  try {
    await http.post(`/admin/finance/withdrawals/${row.id}/reject`, { reason })
    ElMessage.success('已拒绝')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  } finally {
    actingId.value = null
  }
}

onMounted(load)
</script>
