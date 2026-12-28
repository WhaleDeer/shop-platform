<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="status" placeholder="全部状态" clearable style="width: 140px" @change="search">
        <el-option v-for="(label, key) in ORDER_STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-alert
      v-if="list.some((o) => o.status === 'PAID')"
      type="info"
      :closable="false"
      show-icon
      style="margin-bottom: 12px"
      title="待发货订单由 ERP 仓管（WAREHOUSE）在 ERP 端「发货管理」处理；若尚未配置仓管，请到「员工管理」添加 ERP 仓管账号"
    />
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="orderNo" label="订单号" width="200" />
      <el-table-column prop="buyerNickname" label="买家" width="110" />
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
          <el-button size="small" @click="router.push(`/merchant/orders/${row.orderNo}`)">详情</el-button>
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
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, ORDER_STATUS, formatMoney, formatTime, type OrderItem, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface OrderRow {
  id: number
  orderNo: string
  buyerNickname: string
  payAmount: string
  status: string
  createdAt: string
  items?: OrderItem[]
}

function refundedItems(row: OrderRow) {
  return (row.items ?? []).filter((i) => Number(i.refundedAmount ?? 0) > 0)
}

const router = useRouter()
const list = ref<OrderRow[]>([])
const total = ref(0)
const page = ref(1)
const status = ref('')
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<OrderRow>>('/merchant/orders', { params: { page: page.value, pageSize: 10, status: status.value || undefined } })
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

onMounted(load)
</script>

<style scoped>
.refund-note {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: #dc2626;
}
</style>
