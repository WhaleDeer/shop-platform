<template>
  <div class="page-card" v-loading="loading">
    <div class="stat-grid" style="margin-bottom: 12px">
      <div class="stat-card">
        <div class="label">可用余额</div>
        <div class="value">{{ formatMoney(wallet.balance) }}</div>
      </div>
      <div class="stat-card">
        <div class="label">冻结金额</div>
        <div class="value">{{ formatMoney(wallet.frozen) }}</div>
      </div>
    </div>
    <div class="page-card" style="padding: 0">
      <el-table :data="transactions" border>
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="类型" width="120">
          <template #default="{ row }">{{ WALLET_TXN_TYPE[row.type] ?? row.type }}</template>
        </el-table-column>
        <el-table-column label="金额" width="120">
          <template #default="{ row }"><span class="money">{{ formatMoney(row.amount) }}</span></template>
        </el-table-column>
        <el-table-column label="变动后余额" width="130">
          <template #default="{ row }"><span class="money">{{ formatMoney(row.balanceAfter) }}</span></template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="180" />
      </el-table>
      <div class="pager" style="padding: 12px">
        <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="loadTransactions" />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, WALLET_TXN_TYPE, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface WalletTxn {
  id: number
  type: string
  amount: string
  balanceAfter: string
  remark: string | null
  createdAt: string
}

const loading = ref(false)
const wallet = reactive({ balance: '0.00', frozen: '0.00' })
const transactions = ref<WalletTxn[]>([])
const page = ref(1)
const total = ref(0)

async function loadTransactions() {
  const data = await http.get<PageResult<WalletTxn>>('/finance/wallet/transactions', { params: { page: page.value, pageSize: 10 } })
  transactions.value = data.list
  total.value = data.total
}

onMounted(async () => {
  loading.value = true
  try {
    const w = await http.get<{ balance: string; frozen: string }>('/finance/wallet')
    wallet.balance = w.balance
    wallet.frozen = w.frozen
    await loadTransactions()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
})
</script>
