<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="status" placeholder="全部状态" clearable style="width: 140px" @change="search">
        <el-option v-for="(label, key) in AFTER_SALE_STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="afterSaleNo" label="售后单号" width="200" />
      <el-table-column prop="orderNo" label="订单号" width="200" />
      <el-table-column prop="spuName" label="商品" min-width="140" />
      <el-table-column label="类型" width="90">
        <template #default="{ row }">{{ AFTER_SALE_TYPE[row.type] ?? row.type }}</template>
      </el-table-column>
      <el-table-column label="退款金额" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.refundAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'REFUNDED' ? 'success' : row.status === 'REJECTED' ? 'danger' : row.status === 'CANCELLED' ? 'info' : 'warning'">
            {{ AFTER_SALE_STATUS[row.status] ?? row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200">
        <template #default="{ row }">
          <el-button size="small" @click="openDetail(row)">详情</el-button>
          <template v-if="row.status === 'APPLYING'">
            <el-button size="small" type="success" @click="approve(row)">同意</el-button>
            <el-button size="small" type="danger" @click="reject(row)">拒绝</el-button>
          </template>
          <el-button v-if="row.status === 'RETURNING' && row.returnTrackingNo" size="small" type="primary" @click="confirmReceived(row)">确认收货</el-button>
          <el-tag v-else-if="row.status === 'RETURNING'" size="small" type="info">等待买家寄回</el-tag>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="detailVisible" title="售后详情" width="560px">
      <el-descriptions v-if="detail" :column="1" border>
        <el-descriptions-item label="售后单号">{{ detail.afterSaleNo }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ AFTER_SALE_STATUS[detail.status] ?? detail.status }}</el-descriptions-item>
        <el-descriptions-item label="类型">{{ AFTER_SALE_TYPE[detail.type] ?? detail.type }}</el-descriptions-item>
        <el-descriptions-item label="商品">{{ detail.spuName }}（{{ detail.skuName }}）× {{ detail.quantity }}</el-descriptions-item>
        <el-descriptions-item label="退款金额">{{ formatMoney(detail.refundAmount) }}</el-descriptions-item>
        <el-descriptions-item label="原因">{{ detail.reason }}</el-descriptions-item>
        <el-descriptions-item label="说明">{{ detail.description ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="凭证图片">
          <div v-if="detail.images?.length" class="as-images">
            <el-image
              v-for="(img, idx) in detail.images"
              :key="idx"
              :src="img"
              :preview-src-list="detail.images"
              :initial-index="idx"
              fit="cover"
              class="as-image"
            />
          </div>
          <span v-else>-</span>
        </el-descriptions-item>
        <el-descriptions-item label="退货物流">{{ detail.returnCompany ? `${detail.returnCompany} ${detail.returnTrackingNo}` : '-' }}</el-descriptions-item>
        <el-descriptions-item label="拒绝原因">{{ detail.rejectReason ?? '-' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { AFTER_SALE_STATUS, AFTER_SALE_TYPE, ApiError, formatMoney, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface AfterSaleRow {
  id: number
  afterSaleNo: string
  orderNo: string
  spuName: string
  skuName: string
  quantity: number
  type: string
  refundAmount: string
  status: string
  reason: string
  description: string | null
  returnCompany: string | null
  returnTrackingNo: string | null
  rejectReason: string | null
  images?: string[]
}

const list = ref<AfterSaleRow[]>([])
const total = ref(0)
const page = ref(1)
const status = ref('')
const loading = ref(false)
const detailVisible = ref(false)
const detail = ref<AfterSaleRow | null>(null)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<AfterSaleRow>>('/merchant/after-sales', { params: { page: page.value, pageSize: 10, status: status.value || undefined } })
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

async function openDetail(row: AfterSaleRow) {
  try {
    detail.value = await http.get<AfterSaleRow>(`/merchant/after-sales/${row.afterSaleNo}`)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

async function approve(row: AfterSaleRow) {
  try {
    await ElMessageBox.confirm(`确认同意售后 ${row.afterSaleNo}？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/merchant/after-sales/${row.afterSaleNo}/approve`)
    ElMessage.success('已同意')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function reject(row: AfterSaleRow) {
  let reason = ''
  try {
    const res = await ElMessageBox.prompt('请输入拒绝原因', '拒绝售后', { inputPattern: /\S+/, inputErrorMessage: '原因不能为空' })
    reason = res.value
  } catch {
    return
  }
  try {
    await http.post(`/merchant/after-sales/${row.afterSaleNo}/reject`, { reason })
    ElMessage.success('已拒绝')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function confirmReceived(row: AfterSaleRow) {
  try {
    await ElMessageBox.confirm(`确认已收到退货并退款 ${formatMoney(row.refundAmount)}？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/merchant/after-sales/${row.afterSaleNo}/confirm-received`)
    ElMessage.success('已确认收货并退款')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>

<style scoped>
.as-images {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.as-image {
  width: 56px;
  height: 56px;
  border-radius: 4px;
  cursor: zoom-in;
}
</style>
