<template>
  <div class="page" v-loading="loading">
    <template v-if="detail">
      <div class="card section">
        <div class="head">
          <el-tag :type="detail.status === 'REFUNDED' ? 'success' : detail.status === 'REJECTED' ? 'danger' : detail.status === 'CANCELLED' ? 'info' : 'warning'">
            {{ AFTER_SALE_STATUS[detail.status] ?? detail.status }}
          </el-tag>
          <span class="muted">{{ detail.afterSaleNo }}</span>
        </div>
        <div class="row"><span class="muted">商品</span><span>{{ detail.spuName }}（{{ detail.skuName }}）× {{ detail.quantity }}</span></div>
        <div class="row"><span class="muted">店铺</span><span>{{ detail.shopName }}</span></div>
        <div class="row"><span class="muted">类型</span><span>{{ AFTER_SALE_TYPE[detail.type] ?? detail.type }}</span></div>
        <div class="row"><span class="muted">退款金额</span><span class="price">¥{{ detail.refundAmount }}</span></div>
        <div class="row"><span class="muted">原因</span><span>{{ detail.reason }}</span></div>
        <div v-if="detail.description" class="row"><span class="muted">说明</span><span>{{ detail.description }}</span></div>
        <div v-if="detail.rejectReason" class="row"><span class="muted">拒绝原因</span><span>{{ detail.rejectReason }}</span></div>
        <div v-if="detail.returnTrackingNo" class="row"><span class="muted">退货物流</span><span>{{ detail.returnCompany }} {{ detail.returnTrackingNo }}</span></div>
      </div>

      <div class="card section">
        <div class="actions">
          <el-button v-if="detail.status === 'APPLYING'" @click="cancel">撤销申请</el-button>
          <el-button v-if="detail.status === 'RETURNING'" type="primary" @click="shipVisible = true">填写退货物流</el-button>
          <el-button @click="router.push(`/orders/${detail.orderNo}`)">查看订单</el-button>
        </div>
      </div>

      <el-dialog v-model="shipVisible" title="填写退货物流" width="92%" style="max-width: 400px">
        <el-form label-position="top">
          <el-form-item label="物流公司"><el-input v-model="shipForm.company" placeholder="如：顺丰速运" /></el-form-item>
          <el-form-item label="运单号"><el-input v-model="shipForm.trackingNo" /></el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="shipVisible = false">取消</el-button>
          <el-button type="primary" @click="submitShip">提交</el-button>
        </template>
      </el-dialog>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { AFTER_SALE_STATUS, AFTER_SALE_TYPE, ApiError } from '@shop/shared'
import { http } from '@/api/http'

interface AfterSaleDetail {
  afterSaleNo: string
  orderNo: string
  spuName: string
  skuName: string
  quantity: number
  shopName: string
  type: string
  refundAmount: string
  status: string
  reason: string
  description: string | null
  rejectReason: string | null
  returnCompany: string | null
  returnTrackingNo: string | null
}

const route = useRoute()
const router = useRouter()
const detail = ref<AfterSaleDetail | null>(null)
const loading = ref(false)
const shipVisible = ref(false)
const shipForm = reactive({ company: '', trackingNo: '' })

async function load() {
  loading.value = true
  try {
    detail.value = await http.get<AfterSaleDetail>(`/after-sales/${route.params.no}`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function cancel() {
  try {
    await ElMessageBox.confirm('确认撤销该售后申请？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/after-sales/${route.params.no}/cancel`)
    ElMessage.success('已撤销')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function submitShip() {
  if (!shipForm.company || !shipForm.trackingNo) {
    ElMessage.warning('请填写物流公司和运单号')
    return
  }
  try {
    await http.post(`/after-sales/${route.params.no}/return-shipment`, { ...shipForm })
    ElMessage.success('退货物流已提交')
    shipVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '提交失败')
  }
}

onMounted(load)
</script>

<style scoped>
.section {
  margin-bottom: 12px;
}

.head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}

.row {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 4px 0;
}

.actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
