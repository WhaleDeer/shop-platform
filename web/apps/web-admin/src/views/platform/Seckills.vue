<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="status" placeholder="审核状态" clearable style="width: 150px" @change="search">
        <el-option v-for="(label, key) in SECKILL_STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="shopName" label="店铺" min-width="110" />
      <el-table-column prop="spuName" label="商品" min-width="150" />
      <el-table-column prop="skuName" label="SKU" min-width="100" />
      <el-table-column label="原价" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.originalPrice) }}</span></template>
      </el-table-column>
      <el-table-column label="秒杀价" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.seckillPrice) }}</span></template>
      </el-table-column>
      <el-table-column label="库存/已售" width="100">
        <template #default="{ row }">{{ row.seckillStock }} / {{ row.soldCount }}</template>
      </el-table-column>
      <el-table-column label="活动时间" width="230">
        <template #default="{ row }">{{ formatTime(row.startTime) }} ~ {{ formatTime(row.endTime) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 'APPROVED' ? 'success' : row.status === 'PENDING' ? 'warning' : row.status === 'REJECTED' ? 'danger' : 'info'">
            {{ SECKILL_STATUS[row.status] ?? row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="170">
        <template #default="{ row }">
          <template v-if="row.status === 'PENDING'">
            <el-button size="small" type="success" @click="approve(row)">通过</el-button>
            <el-button size="small" type="danger" @click="reject(row)">拒绝</el-button>
          </template>
          <el-button v-else-if="row.status === 'APPROVED'" size="small" type="danger" @click="stop(row)">停止活动</el-button>
          <span v-else-if="row.rejectReason">{{ row.rejectReason }}</span>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, SECKILL_STATUS, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface SeckillRow {
  id: number
  shopName: string
  spuName: string
  skuName: string
  originalPrice: string
  seckillPrice: string
  seckillStock: number
  soldCount: number
  startTime: string
  endTime: string
  status: string
  rejectReason: string | null
}

const list = ref<SeckillRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const status = ref('')
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<SeckillRow>>('/admin/seckills', { params: { page: page.value, pageSize, status: status.value } })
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

async function approve(row: SeckillRow) {
  try {
    await http.post(`/admin/seckills/${row.id}/review`, { approve: true })
    ElMessage.success('已通过')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function reject(row: SeckillRow) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('请输入拒绝原因', '拒绝秒杀活动', { inputPattern: /\S+/, inputErrorMessage: '原因不能为空' })
    reason = result.value
  } catch {
    return
  }
  try {
    await http.post(`/admin/seckills/${row.id}/review`, { approve: false, rejectReason: reason })
    ElMessage.success('已拒绝')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function stop(row: SeckillRow) {
  try {
    await ElMessageBox.confirm(`确认停止「${row.spuName}」的秒杀活动？停止后用户端立即下架`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/admin/seckills/${row.id}/stop`)
    ElMessage.success('已停止')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
