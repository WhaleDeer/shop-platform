<template>
  <div class="page orders-page">
    <div class="page-head"><h2>我的订单</h2><span>查看订单状态与售后</span></div>

    <el-tabs v-model="status" class="order-tabs" @tab-change="onTabChange">
      <el-tab-pane label="全部" name="" />
      <el-tab-pane v-for="(label, key) in ORDER_STATUS" :key="key" :label="label" :name="key" />
    </el-tabs>

    <div v-loading="loading" class="order-wrap">
      <div v-for="o in orders" :key="o.id" class="order-card">
        <div class="order-head">
          <span>{{ formatTime(o.createdAt) }}</span>
          <span class="muted">订单号：{{ o.orderNo }}</span>
          <span class="status" :class="`status-${statusClass(o.status)}`">{{ ORDER_STATUS[o.status] ?? o.status }}</span>
        </div>
        <div class="order-body">
          <router-link :to="`/shop/${o.merchantId}`" class="order-shop"><AppIcon name="shop" />{{ o.shopName }}</router-link>
          <div class="order-items">
            <div v-for="it in o.items ?? []" :key="it.id" class="oi">
              <router-link :to="`/product/${it.spuId}`" class="oi-main">
                <div class="oi-thumb">
                  <img v-if="it.skuImage" :src="it.skuImage" :alt="it.spuName">
                  <template v-else>{{ it.spuName.slice(0, 2) }}</template>
                </div>
                <div class="oi-info">
                  <div class="oi-name">{{ it.spuName }}</div>
                  <div class="oi-spec">{{ it.skuName }} × {{ it.quantity }}</div>
                </div>
              </router-link>
              <div class="oi-price">¥{{ it.payAmount }}</div>
            </div>
          </div>
          <div class="order-side">实付金额<span class="amount">¥{{ o.payAmount }}</span></div>
        </div>
        <div class="order-actions">
          <el-button v-if="o.status === 'PENDING_PAY'" size="small" @click="cancel(o)">取消订单</el-button>
          <el-button v-if="o.status === 'PENDING_PAY'" size="small" type="primary" @click="router.push(`/pay/${o.orderNo}`)">
            去支付
          </el-button>
          <el-button size="small" @click="router.push(`/orders/${o.orderNo}`)">查看订单</el-button>
        </div>
      </div>
    </div>

    <el-empty v-if="!loading && !orders.length" description="暂无订单" />
    <div v-if="total > pageSize" class="pager">
      <el-pagination
        v-model:current-page="page"
        :page-size="pageSize"
        :total="total"
        layout="prev, pager, next"
        background
        @current-change="load"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, ORDER_STATUS, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'

interface OrderRow {
  id: number
  orderNo: string
  merchantId: number
  shopName: string
  status: string
  payAmount: string
  createdAt: string
  items?: { id: number; spuId: number; spuName: string; skuName: string; skuImage?: string | null; quantity: number; payAmount: string }[]
}

const route = useRoute()
const router = useRouter()
const orders = ref<OrderRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const status = ref(typeof route.query.status === 'string' ? route.query.status : '')

function statusClass(s: string) {
  switch (s) {
    case 'PENDING_PAY':
      return 'pending'
    case 'PAID':
    case 'SHIPPED':
      return 'shipping'
    case 'COMPLETED':
      return 'done'
    case 'CANCELLED':
    case 'REFUNDED':
      return 'closed'
    default:
      return 'pending'
  }
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<OrderRow>>('/orders', {
      params: { status: status.value || undefined, page: page.value, pageSize },
    })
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
.order-tabs :deep(.el-tabs__header) {
  margin: 0 0 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  overflow: hidden;
}

.order-tabs :deep(.el-tabs__nav-wrap) {
  padding: 0 8px;
}

.order-tabs :deep(.el-tabs__nav-wrap::after) {
  display: none;
}

.order-tabs :deep(.el-tabs__item) {
  height: 40px;
  padding: 0 15px;
  font-size: var(--font-sm);
  color: var(--text-2);
}

.order-tabs :deep(.el-tabs__item.is-active) {
  color: var(--brand);
  font-weight: 700;
}

.order-tabs :deep(.el-tabs__active-bar) {
  height: 2px;
  border-radius: 2px;
  background: var(--brand);
}

.order-wrap {
  min-height: 120px;
}

.order-card {
  margin-bottom: 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  overflow: hidden;
}

.order-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  padding: 8px 14px;
  border-bottom: 1px solid var(--color-border);
  background: var(--surface-subtle);
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.order-head .status {
  margin-left: auto;
  font-weight: 600;
}

.status-pending {
  color: var(--color-warning);
}

.status-shipping {
  color: var(--color-primary);
}

.status-done {
  color: var(--color-success);
}

.status-closed {
  color: var(--color-muted);
}

.order-body {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 11px 14px;
}

.order-shop {
  width: 108px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: var(--font-sm);
  font-weight: 600;
}

.order-shop:hover {
  color: var(--brand);
}

.order-shop .app-icon {
  color: var(--brand);
  font-size: 14px;
}

.order-items {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.oi {
  display: flex;
  align-items: center;
  gap: 9px;
  min-width: 0;
}

.oi-main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 9px;
  color: inherit;
}

.oi-main:hover .oi-name {
  color: var(--brand);
}

.oi-thumb {
  width: 52px;
  height: 52px;
  flex-shrink: 0;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  overflow: hidden;
  background: var(--surface-muted);
  color: var(--text-3);
  font-size: var(--font-xs);
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.oi-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.oi-info {
  flex: 1;
  min-width: 0;
}

.oi-name {
  font-size: var(--font-sm);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.oi-name:hover {
  color: var(--brand);
}

.oi-spec {
  margin-top: 2px;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.oi-price {
  font-size: var(--font-xs);
  color: var(--text-2);
  text-align: right;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.order-side {
  width: 130px;
  flex-shrink: 0;
  padding-left: 10px;
  border-left: 1px solid var(--color-border);
  text-align: right;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.order-side .amount {
  display: block;
  font-size: var(--font-md);
  font-weight: 700;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}

.order-actions {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
  padding: 0 14px 12px;
}

@media (max-width: 767px) {
  .order-tabs :deep(.el-tabs__item) {
    padding: 0 9px;
    font-size: var(--font-xs);
  }

  .order-head {
    gap: 6px 10px;
    padding: 7px 10px;
    font-size: 11px;
  }

  .order-head .status {
    margin-left: 0;
  }

  .order-body {
    flex-wrap: wrap;
    gap: 7px;
    padding: 9px 10px;
  }

  .order-shop {
    width: 100%;
    font-size: var(--font-xs);
  }

  .oi-thumb {
    width: 46px;
    height: 46px;
  }

  .oi-name {
    font-size: var(--font-xs);
  }

  .order-side {
    width: 100%;
    padding: 7px 0 0;
    border-left: 0;
    border-top: 1px dashed var(--color-border);
    display: flex;
    align-items: baseline;
    justify-content: flex-end;
    gap: 5px;
    text-align: left;
  }

  .order-side .amount {
    display: inline;
    font-size: 15px;
  }

  .order-actions {
    gap: 6px;
    padding: 0 10px 10px;
  }
}
</style>
