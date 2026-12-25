<template>
  <div class="page-card">
    <el-tabs v-model="tab" @tab-change="load">
      <el-tab-pane label="待发货订单" name="pending" />
      <el-tab-pane label="已发货记录" name="shipped" />
    </el-tabs>

    <template v-if="tab === 'pending'">
      <el-table :data="pendingList" v-loading="loading" border>
        <el-table-column prop="orderNo" label="订单号" width="200" />
        <el-table-column prop="buyerNickname" label="买家" width="100" />
        <el-table-column label="金额" width="100">
          <template #default="{ row }"><span class="money">{{ formatMoney(row.payAmount) }}</span></template>
        </el-table-column>
        <el-table-column label="收货地址" min-width="200">
          <template #default="{ row }">{{ row.receiverName }} {{ row.receiverPhone }} {{ row.receiverProvince }}{{ row.receiverCity }}{{ row.receiverDistrict }}{{ row.receiverDetail }}</template>
        </el-table-column>
        <el-table-column label="商品" min-width="180">
          <template #default="{ row }">
            <div v-for="it in row.items ?? []" :key="it.id">{{ it.spuName }}（{{ it.skuName }}）× {{ it.quantity }}</div>
          </template>
        </el-table-column>
        <el-table-column v-if="isWarehouse" label="操作" width="100">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="openShip(row)">发货</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination v-model:current-page="pendingPage" :page-size="10" :total="pendingTotal" layout="total, prev, pager, next" @current-change="loadPending" />
      </div>
    </template>

    <template v-else>
      <el-table :data="shippedList" v-loading="loading" border>
        <el-table-column prop="orderNo" label="订单号" width="200" />
        <el-table-column prop="logisticsCompanyName" label="物流公司" width="110" />
        <el-table-column prop="trackingNo" label="运单号" width="160" />
        <el-table-column prop="orderStatus" label="订单状态" width="100" />
        <el-table-column label="发货时间" width="170">
          <template #default="{ row }">{{ formatTime(row.shippedAt) }}</template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination v-model:current-page="shippedPage" :page-size="10" :total="shippedTotal" layout="total, prev, pager, next" @current-change="loadShipped" />
      </div>
    </template>

    <el-dialog v-model="shipVisible" title="订单发货" width="420px">
      <el-form label-width="90px">
        <el-form-item label="订单号">{{ shipTarget?.orderNo }}</el-form-item>
        <el-form-item label="物流公司">
          <el-select v-model="shipForm.logisticsCompanyCode" style="width: 100%">
            <el-option v-for="c in companies" :key="c.code" :label="c.name" :value="c.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="运单号"><el-input v-model="shipForm.trackingNo" placeholder="请输入运单号" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="shipVisible = false">取消</el-button>
        <el-button type="primary" @click="submitShip">确认发货</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface PendingOrder {
  id: number
  orderNo: string
  buyerNickname: string
  payAmount: string
  receiverName: string
  receiverPhone: string
  receiverProvince: string
  receiverCity: string
  receiverDistrict: string
  receiverDetail: string
  items?: { id: number; spuName: string; skuName: string; quantity: number }[]
}

interface ShipmentRow {
  id: number
  orderNo: string
  logisticsCompanyName: string
  trackingNo: string
  orderStatus: string
  shippedAt: string
}

const auth = useAuthStore()
const isWarehouse = computed(() => auth.staff?.staffRole === 'WAREHOUSE')
const tab = ref('pending')
const loading = ref(false)
const pendingList = ref<PendingOrder[]>([])
const pendingTotal = ref(0)
const pendingPage = ref(1)
const shippedList = ref<ShipmentRow[]>([])
const shippedTotal = ref(0)
const shippedPage = ref(1)
const companies = ref<{ code: string; name: string }[]>([])
const shipVisible = ref(false)
const shipTarget = ref<PendingOrder | null>(null)
const shipForm = reactive({ logisticsCompanyCode: 'SF', trackingNo: '' })

async function loadPending() {
  loading.value = true
  try {
    const data = await http.get<PageResult<PendingOrder>>('/erp/shipments/pending', { params: { page: pendingPage.value, pageSize: 10 } })
    pendingList.value = data.list
    pendingTotal.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadShipped() {
  loading.value = true
  try {
    const data = await http.get<PageResult<ShipmentRow>>('/erp/shipments', { params: { page: shippedPage.value, pageSize: 10 } })
    shippedList.value = data.list
    shippedTotal.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function load() {
  if (tab.value === 'pending') {
    loadPending()
  } else {
    loadShipped()
  }
}

async function openShip(row: PendingOrder) {
  if (!companies.value.length) {
    try {
      companies.value = await http.get<{ code: string; name: string }[]>('/erp/logistics-companies')
    } catch {
      // 忽略
    }
  }
  shipTarget.value = row
  shipForm.logisticsCompanyCode = 'SF'
  shipForm.trackingNo = ''
  shipVisible.value = true
}

async function submitShip() {
  if (!shipTarget.value || !shipForm.trackingNo) {
    ElMessage.warning('请填写运单号')
    return
  }
  try {
    await http.post('/erp/shipments', { orderNo: shipTarget.value.orderNo, ...shipForm })
    ElMessage.success('发货成功')
    shipVisible.value = false
    await loadPending()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '发货失败')
  }
}

onMounted(loadPending)
</script>
