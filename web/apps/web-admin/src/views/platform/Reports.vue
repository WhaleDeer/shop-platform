<template>
  <div class="page-card">
    <div class="toolbar">
      <el-date-picker v-model="range" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" />
      <el-button type="primary" @click="load">查询</el-button>
    </div>
    <div class="stat-grid">
      <div class="stat-card">
        <div class="label">订单数</div>
        <div class="value">{{ overview.orderCount ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">GMV</div>
        <div class="value">{{ formatMoney(overview.gmv) }}</div>
      </div>
      <div class="stat-card">
        <div class="label">退款金额</div>
        <div class="value">{{ formatMoney(overview.refundAmount) }}</div>
      </div>
      <div class="stat-card">
        <div class="label">佣金收入</div>
        <div class="value">{{ formatMoney(overview.commission) }}</div>
      </div>
      <div class="stat-card">
        <div class="label">新增用户</div>
        <div class="value">{{ overview.newUsers ?? 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="label">新增商家</div>
        <div class="value">{{ overview.newMerchants ?? 0 }}</div>
      </div>
    </div>
    <div v-if="overview.start" class="muted" style="margin-top: 10px">统计区间：{{ overview.start }} ~ {{ overview.end }}</div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatMoney } from '@shop/shared'
import { http } from '@/api/http'

interface Overview {
  start?: string
  end?: string
  orderCount?: number
  gmv?: string
  refundAmount?: string
  commission?: string
  newUsers?: number
  newMerchants?: number
}

const overview = reactive<Overview>({})
const range = ref<[string, string] | null>(null)

async function load() {
  try {
    const params: Record<string, string> = {}
    if (range.value) {
      params.start = range.value[0]
      params.end = range.value[1]
    }
    Object.assign(overview, await http.get<Overview>('/admin/reports/overview', { params }))
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

onMounted(load)
</script>
