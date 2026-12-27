<template>
  <div class="page-card">
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column label="类型" width="120">
        <template #default="{ row }">
          <el-tag v-if="row.type === 'COMMISSION'" :type="Number(row.amount) > 0 ? 'success' : 'warning'" size="small">
            {{ Number(row.amount) > 0 ? '佣金冲回' : '平台佣金' }}
          </el-tag>
          <span v-else>{{ LEDGER_TYPE[row.type] ?? row.type }}</span>
        </template>
      </el-table-column>
      <el-table-column label="金额" width="120">
        <template #default="{ row }">
          <span class="money" :class="Number(row.amount) < 0 ? 'amount-out' : 'amount-in'">{{ formatMoney(row.amount) }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="orderId" label="订单 ID" width="90" />
      <el-table-column prop="settlementId" label="结算单 ID" width="100" />
      <el-table-column prop="remark" label="备注" min-width="160" />
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, LEDGER_TYPE, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface LedgerRow {
  id: number
  type: string
  amount: string
  orderId: number | null
  settlementId: number | null
  remark: string | null
  createdAt: string
}

const list = ref<LedgerRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<LedgerRow>>('/finance/ledgers', { params: { page: page.value, pageSize: 10 } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.amount-in {
  color: #15803d;
}

.amount-out {
  color: #dc2626;
}
</style>
