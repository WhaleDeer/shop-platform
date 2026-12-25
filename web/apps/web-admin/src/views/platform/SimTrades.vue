<template>
  <div class="page-card">
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="channelTradeNo" label="渠道交易号" width="200" />
      <el-table-column prop="channel" label="渠道" width="110" />
      <el-table-column prop="bizType" label="业务" width="100" />
      <el-table-column prop="outTradeNo" label="外部单号" width="200" />
      <el-table-column label="金额" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.amount) }}</span></template>
      </el-table-column>
      <el-table-column label="交易状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'SUCCESS' ? 'success' : 'danger'">{{ row.status === 'SUCCESS' ? '成功' : '失败' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="通知状态" width="110">
        <template #default="{ row }">
          <el-tag :type="row.notifyStatus === 'SUCCESS' ? 'success' : row.notifyStatus === 'FAILED' ? 'danger' : 'warning'">{{ row.notifyStatus ?? '-' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="notifyAttempts" label="重试次数" width="90" />
      <el-table-column label="创建时间" width="170">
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
import { ApiError, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface TradeRow {
  id: number
  channelTradeNo: string
  channel: string
  bizType: string
  outTradeNo: string
  amount: string
  status: string
  notifyStatus: string | null
  notifyAttempts: number | null
  createdAt: string
}

const list = ref<TradeRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<TradeRow>>('/admin/finance/sim-trades', { params: { page: page.value, pageSize: 10 } })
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
