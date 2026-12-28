<template>
  <div class="page-card" v-loading="loading">
    <div class="toolbar">
      <el-button @click="router.push('/merchant/orders')">返回列表</el-button>
    </div>
    <el-alert
      v-if="order && order.status === 'PAID'"
      type="info"
      :closable="false"
      show-icon
      style="margin-bottom: 12px"
      title="该订单待发货：请由 ERP 仓管（WAREHOUSE）在 ERP 端「发货管理」执行发货"
    />
    <template v-if="order">
      <el-descriptions :column="2" border>
        <el-descriptions-item label="订单号">{{ order.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ ORDER_STATUS[order.status] ?? order.status }}</el-descriptions-item>
        <el-descriptions-item label="买家">{{ order.buyerNickname }}（{{ order.buyerLoginName }}）</el-descriptions-item>
        <el-descriptions-item label="下单时间">{{ formatTime(order.createdAt) }}</el-descriptions-item>
        <el-descriptions-item label="收货地址">
          {{ order.receiverName }} {{ order.receiverPhone }} {{ order.receiverProvince }}{{ order.receiverCity }}{{ order.receiverDistrict }}{{ order.receiverDetail }}
        </el-descriptions-item>
        <el-descriptions-item label="物流">
          <span v-if="order.shipment">{{ order.shipment.logisticsCompanyName }} · {{ order.shipment.trackingNo }}（{{ formatTime(order.shipment.shippedAt) }}）</span>
          <span v-else>未发货</span>
        </el-descriptions-item>
      </el-descriptions>

      <el-table :data="order.items ?? []" border style="margin-top: 12px">
        <el-table-column prop="spuName" label="商品" min-width="160" />
        <el-table-column prop="skuName" label="SKU" width="120" />
        <el-table-column label="单价" width="100">
          <template #default="{ row }">{{ formatMoney(row.unitPrice) }}</template>
        </el-table-column>
        <el-table-column prop="quantity" label="数量" width="80" />
        <el-table-column label="小计" width="110">
          <template #default="{ row }">{{ formatMoney(row.itemAmount) }}</template>
        </el-table-column>
        <el-table-column label="优惠分摊" width="110">
          <template #default="{ row }">{{ formatMoney(row.discountAmount) }}</template>
        </el-table-column>
        <el-table-column label="实付" width="110">
          <template #default="{ row }">{{ formatMoney(row.payAmount) }}</template>
        </el-table-column>
        <el-table-column label="已退款" width="110">
          <template #default="{ row }">{{ formatMoney(row.refundedAmount) }}</template>
        </el-table-column>
      </el-table>

      <div class="amounts">
        <div>商品金额：{{ formatMoney(order.itemAmount) }}</div>
        <div>满减：-{{ formatMoney(order.promotionReduce) }}</div>
        <div>优惠券：-{{ formatMoney(order.couponDiscount) }}</div>
        <div>实付：<strong class="price">{{ formatMoney(order.payAmount) }}</strong></div>
        <div>已退款：{{ formatMoney(order.refundAmount) }}</div>
      </div>

      <el-timeline style="margin-top: 16px">
        <el-timeline-item v-for="log in order.statusLogs ?? []" :key="log.id" :timestamp="formatTime(log.createdAt)">
          {{ log.remark || (ORDER_STATUS[log.toStatus] ?? log.toStatus) }}
        </el-timeline-item>
      </el-timeline>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, ORDER_STATUS, formatMoney, formatTime, type OrderDetail } from '@shop/shared'
import { http } from '@/api/http'

const route = useRoute()
const router = useRouter()
const order = ref<OrderDetail | null>(null)
const loading = ref(false)

onMounted(async () => {
  loading.value = true
  try {
    order.value = await http.get<OrderDetail>(`/merchant/orders/${route.params.orderNo}`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.amounts {
  display: flex;
  gap: 20px;
  flex-wrap: wrap;
  margin-top: 12px;
  justify-content: flex-end;
}
</style>
