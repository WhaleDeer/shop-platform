<template>
  <div class="page">
    <div class="page-title">我的订单</div>
    <el-tabs v-model="status" @tab-change="onTabChange">
      <el-tab-pane label="全部" name="" />
      <el-tab-pane v-for="(label, key) in ORDER_STATUS" :key="key" :label="label" :name="key" />
    </el-tabs>

    <div v-loading="loading">
      <div v-for="o in orders" :key="o.id" class="card order-card">
        <div class="order-head">
          <span class="muted">{{ o.orderNo }}</span>
          <span class="shop">{{ o.shopName }}</span>
          <el-tag size="small" :type="tagType(o.status)">{{ ORDER_STATUS[o.status] ?? o.status }}</el-tag>
        </div>
        <div v-for="it in o.items ?? []" :key="it.id" class="order-item" @click="router.push(`/orders/${o.orderNo}`)">
          <div class="item-name ellipsis">{{ it.spuName }}（{{ it.skuName }}） × {{ it.quantity }}</div>
          <div>¥{{ it.payAmount }}</div>
        </div>
        <div class="order-foot">
          <span class="muted">{{ formatTime(o.createdAt) }}</span>
          <span>实付 <span class="price">¥{{ o.payAmount }}</span></span>
        </div>
        <div class="order-actions">
          <el-button v-if="o.status === 'PENDING_PAY'" size="small" @click="cancel(o)">取消订单</el-button>
          <el-button v-if="o.status === 'PENDING_PAY'" size="small" type="primary" @click="router.push(`/orders/${o.orderNo}`)">去支付</el-button>
          <el-button size="small" @click="router.push(`/orders/${o.orderNo}`)">查看详情</el-button>
        </div>
      </div>
    </div>
    <el-empty v-if="!loading && !orders.length" description="暂无订单" />
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="pageSize" :total="total" layout="prev, pager, next" background small @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, ORDER_STATUS, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface OrderRow {
  id: number
  orderNo: string
  shopName: string
  status: string
  payAmount: string
  createdAt: string
  items?: { id: number; spuName: string; skuName: string; quantity: number; payAmount: string }[]
}

const route = useRoute()
const router = useRouter()
const orders = ref<OrderRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const status = ref(typeof route.query.status === 'string' ? route.query.status : '')

function tagType(s: string) {
  switch (s) {
    case 'PENDING_PAY': return 'warning'
    case 'PAID': return 'primary'
    case 'SHIPPED': return 'success'
    case 'COMPLETED': return 'success'
    default: return 'info'
  }
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<OrderRow>>('/orders', { params: { status: status.value || undefined, page: page.value, pageSize } })
    orders.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function onTabChange() {
  page.value = 1
  load()
}

async function cancel(o: OrderRow) {
  try {
    await ElMessageBox.confirm('确认取消该订单？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/orders/${o.orderNo}/cancel`)
    ElMessage.success('订单已取消')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>

<style scoped>
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 8px;
}

.order-card {
  margin-bottom: 12px;
}

.order-head {
  display: flex;
  align-items: center;
  gap: 8px;
  justify-content: space-between;
  margin-bottom: 6px;
}

.shop {
  flex: 1;
  font-weight: 600;
}

.order-item {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 6px 0;
  border-top: 1px solid var(--color-border);
  cursor: pointer;
}

.item-name {
  flex: 1;
  min-width: 0;
}

.order-foot {
  display: flex;
  justify-content: space-between;
  padding-top: 6px;
  border-top: 1px solid var(--color-border);
}

.order-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 8px;
}

.pager {
  display: flex;
  justify-content: center;
  margin-top: 12px;
}
</style>
