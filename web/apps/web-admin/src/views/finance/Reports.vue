<template>
  <div class="page-card">
    <el-tabs v-model="tab">
      <el-tab-pane label="销售日报" name="sales">
        <div class="toolbar">
          <el-date-picker v-model="salesRange" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" />
          <el-button type="primary" @click="loadSales">查询</el-button>
        </div>
        <el-table :data="sales" v-loading="loading" border>
          <el-table-column prop="bizDate" label="日期" width="120" />
          <el-table-column prop="orderCount" label="订单数" width="90" />
          <el-table-column label="销售额" width="120">
            <template #default="{ row }"><span class="money">{{ formatMoney(row.salesAmount) }}</span></template>
          </el-table-column>
          <el-table-column label="退款" width="110">
            <template #default="{ row }"><span class="money">{{ formatMoney(row.refundAmount) }}</span></template>
          </el-table-column>
          <el-table-column label="佣金" width="110">
            <template #default="{ row }"><span class="money">{{ formatMoney(row.commissionAmount) }}</span></template>
          </el-table-column>
          <el-table-column label="净额" width="120">
            <template #default="{ row }"><span class="money">{{ formatMoney(row.netAmount) }}</span></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="库存报表" name="stock">
        <el-table :data="stock" v-loading="loading" border>
          <el-table-column prop="warehouseName" label="仓库" width="100" />
          <el-table-column prop="skuCode" label="SKU 编码" width="130" />
          <el-table-column prop="skuName" label="SKU 名称" min-width="140" />
          <el-table-column prop="stock" label="在库" width="80" />
          <el-table-column prop="lockedStock" label="锁定" width="80" />
          <el-table-column prop="availableStock" label="可用" width="80" />
          <el-table-column prop="warnStock" label="预警值" width="80" />
          <el-table-column label="预警" width="80">
            <template #default="{ row }">
              <el-tag v-if="row.lowStock" type="danger" size="small">预警</el-tag>
              <span v-else>-</span>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="销量 Top" name="top">
        <div class="toolbar">
          <el-date-picker v-model="topRange" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" />
          <el-input-number v-model="topLimit" :min="1" :max="100" />
          <el-button type="primary" @click="loadTop">查询</el-button>
        </div>
        <el-table :data="topItems" v-loading="loading" border>
          <el-table-column prop="spuName" label="商品" min-width="160" />
          <el-table-column prop="skuName" label="SKU" width="120" />
          <el-table-column prop="quantity" label="销量" width="90" />
          <el-table-column label="销售额" width="120">
            <template #default="{ row }"><span class="money">{{ formatMoney(row.salesAmount) }}</span></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatMoney } from '@shop/shared'
import { http } from '@/api/http'

interface SalesRow {
  bizDate: string
  orderCount: number
  salesAmount: string
  refundAmount: string
  commissionAmount: string
  netAmount: string
}

interface StockRow {
  id: number
  warehouseName: string
  skuCode: string
  skuName: string
  stock: number
  lockedStock: number
  availableStock: number
  warnStock: number
  lowStock: boolean
}

interface TopRow {
  spuName: string
  skuName: string
  quantity: number
  salesAmount: string
}

const tab = ref('sales')
const loading = ref(false)
const sales = ref<SalesRow[]>([])
const stock = ref<StockRow[]>([])
const topItems = ref<TopRow[]>([])
const salesRange = ref<[string, string] | null>(null)
const topRange = ref<[string, string] | null>(null)
const topLimit = ref(20)

async function loadSales() {
  loading.value = true
  try {
    const params: Record<string, string> = {}
    if (salesRange.value) {
      params.start = salesRange.value[0]
      params.end = salesRange.value[1]
    }
    sales.value = await http.get<SalesRow[]>('/finance/reports/sales', { params })
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadStock() {
  loading.value = true
  try {
    stock.value = await http.get<StockRow[]>('/finance/reports/stock')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadTop() {
  loading.value = true
  try {
    const params: Record<string, string | number> = { limit: topLimit.value }
    if (topRange.value) {
      params.start = topRange.value[0]
      params.end = topRange.value[1]
    }
    topItems.value = await http.get<TopRow[]>('/finance/reports/items/top', { params })
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  await loadSales()
  await loadStock()
  await loadTop()
})
</script>
