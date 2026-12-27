<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="orderNo" placeholder="订单号" style="width: 200px" clearable @keyup.enter="search" />
      <el-select v-model="status" placeholder="状态" clearable style="width: 140px" @change="search">
        <el-option v-for="(label, key) in ORDER_STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="orderNo" label="订单号" width="200" />
      <el-table-column prop="shopName" label="店铺" width="120" />
      <el-table-column prop="buyerNickname" label="买家" width="100" />
      <el-table-column label="金额" width="110">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.payAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="190">
        <template #default="{ row }">
          <el-tag :type="row.status === 'PENDING_PAY' ? 'warning' : (row.status === 'CANCELLED' || row.status === 'REFUNDED') ? 'info' : 'success'">
            {{ ORDER_STATUS[row.status] ?? row.status }}
          </el-tag>
          <div v-if="row.status === 'PAID' && refundedItems(row).length" class="refund-note">
            已退款商品：{{ refundedItems(row).map((i) => `${i.spuName}×${i.quantity}`).join('、') }}
          </div>
        </template>
      </el-table-column>
      <el-table-column label="下单时间" width="170">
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

    <el-dialog v-model="detailVisible" title="订单详情（只读）" width="680px">
      <template v-if="detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="订单号">{{ detail.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ ORDER_STATUS[detail.status] ?? detail.status }}</el-descriptions-item>
          <el-descriptions-item label="店铺">{{ detail.shopName }}</el-descriptions-item>
          <el-descriptions-item label="买家">{{ detail.buyerNickname }}</el-descriptions-item>
          <el-descriptions-item label="商品金额">{{ formatMoney(detail.itemAmount) }}</el-descriptions-item>
          <el-descriptions-item label="实付">{{ formatMoney(detail.payAmount) }}</el-descriptions-item>
          <el-descriptions-item label="已退款">{{ formatMoney(detail.refundAmount) }}</el-descriptions-item>
          <el-descriptions-item label="下单时间">{{ formatTime(detail.createdAt) }}</el-descriptions-item>
        </el-descriptions>
        <el-table :data="detail.items ?? []" border size="small" style="margin-top: 10px">
          <el-table-column prop="spuName" label="商品" min-width="150" />
          <el-table-column prop="skuName" label="SKU" width="110" />
          <el-table-column prop="quantity" label="数量" width="70" />
          <el-table-column label="实付" width="100">
            <template #default="{ row }">{{ formatMoney(row.payAmount) }}</template>
          </el-table-column>
          <el-table-column label="已退款" width="100">
            <template #default="{ row }">
              <span :class="{ 'refund-amount': Number(row.refundedAmount ?? 0) > 0 }">{{ formatMoney(row.refundedAmount) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, ORDER_STATUS, formatMoney, formatTime, type OrderDetail, type OrderItem, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface OrderRow {
  id: number
  orderNo: string
  shopName: string
  buyerNickname: string
  payAmount: string
  status: string
  createdAt: string
  items?: OrderItem[]
}

function refundedItems(row: OrderRow) {
  return (row.items ?? []).filter((i) => Number(i.refundedAmount ?? 0) > 0)
}

const list = ref<OrderRow[]>([])
const total = ref(0)
const page = ref(1)
const orderNo = ref('')
const status = ref('')
const loading = ref(false)
const detailVisible = ref(false)
const detail = ref<OrderDetail | null>(null)

async function load() {
  loading.value = true
  try {
    const params: Record<string, string | number> = { page: page.value, pageSize: 10 }
    if (orderNo.value) params.orderNo = orderNo.value
    if (status.value) params.status = status.value
    const data = await http.get<PageResult<OrderRow>>('/admin/orders', { params })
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

async function openDetail(row: OrderRow) {
  try {
    detail.value = await http.get<OrderDetail>(`/admin/orders/${row.orderNo}`)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

onMounted(load)
</script>

<style scoped>
.refund-note {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: #dc2626;
}

.refund-amount {
  color: #dc2626;
  font-weight: 600;
}
</style>
