<template>
  <div class="page as-detail-page" v-loading="loading">
    <div class="crumb">
      <router-link to="/after-sales">我的售后</router-link>
      <AppIcon name="chev" />
      <span>售后详情</span>
    </div>

    <template v-if="detail">
      <div class="card section as-hero">
        <div class="as-hero-top">
          <div>
            <div class="as-status-title">{{ statusTitle }}</div>
            <div class="muted as-no">售后单号 {{ detail.afterSaleNo }}</div>
          </div>
          <el-tag size="large" :type="tagType(detail.status)">{{ AFTER_SALE_STATUS[detail.status] ?? detail.status }}</el-tag>
        </div>

        <el-steps v-if="!isClosed" :active="stepActive" finish-status="success" align-center class="as-steps">
          <el-step title="提交申请" :description="detail.createdAt ? formatTime(detail.createdAt) : ''" />
          <el-step title="商家审核" />
          <el-step title="退货寄回" :description="detail.type === 'REFUND_ONLY' ? '仅退款无需退货' : ''" />
          <el-step title="退款完成" />
        </el-steps>
        <el-alert
          v-else
          :type="detail.status === 'REJECTED' ? 'error' : 'info'"
          :closable="false"
          show-icon
          :title="detail.status === 'REJECTED' ? `申请被商家拒绝：${detail.rejectReason || '未填写拒绝原因'}` : '售后申请已撤销'"
        />
      </div>

      <div class="card section">
        <div class="section-title">商品信息</div>
        <div class="as-product">
          <div class="as-thumb">
            <img v-if="detail.skuImage" :src="detail.skuImage" :alt="detail.spuName">
            <span v-else>{{ detail.spuName.slice(0, 2) }}</span>
          </div>
          <div class="as-product-info">
            <div class="as-name">{{ detail.spuName }}</div>
            <div class="muted">{{ detail.skuName }} × {{ detail.quantity }}</div>
            <div class="muted">{{ detail.shopName }}</div>
          </div>
          <div class="as-refund">
            <div class="muted">退款金额</div>
            <div class="price">¥{{ detail.refundAmount }}</div>
          </div>
        </div>
      </div>

      <div class="card section">
        <div class="section-title">售后信息</div>
        <div class="info-row"><span class="muted">售后类型</span><span>{{ AFTER_SALE_TYPE[detail.type] ?? detail.type }}</span></div>
        <div class="info-row"><span class="muted">退款金额</span><span class="price">¥{{ detail.refundAmount }}</span></div>
        <div class="info-row"><span class="muted">申请原因</span><span>{{ detail.reason }}</span></div>
        <div v-if="detail.description" class="info-row"><span class="muted">问题说明</span><span>{{ detail.description }}</span></div>
        <div v-if="detail.returnTrackingNo" class="info-row">
          <span class="muted">退货物流</span><span>{{ detail.returnCompany }} · {{ detail.returnTrackingNo }}</span>
        </div>
        <div v-if="detail.rejectReason && !isClosed" class="info-row">
          <span class="muted">拒绝原因</span><span class="reject-text">{{ detail.rejectReason }}</span>
        </div>
        <div v-if="detail.images?.length" class="info-block">
          <div class="muted">凭证图片</div>
          <div class="as-images">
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
        </div>
      </div>

      <div class="as-actions">
        <el-button v-if="detail.status === 'APPLYING'" :loading="cancelBusy" :disabled="cancelBusy" @click="cancel">撤销申请</el-button>
        <el-button v-if="detail.status === 'RETURNING'" type="primary" @click="openShip">{{ detail.returnTrackingNo ? '修改退货物流' : '填写退货物流' }}</el-button>
        <el-button v-if="detail.status === 'REJECTED' || detail.status === 'CANCELLED'" type="primary" @click="router.push(`/orders/${detail.orderNo}`)">重新申请售后</el-button>
        <el-button @click="router.push(`/orders/${detail.orderNo}`)">查看订单</el-button>
      </div>

      <el-dialog v-model="shipVisible" title="填写退货物流" width="92%" style="max-width: 420px">
        <el-form label-position="top">
          <el-form-item label="物流公司" required>
            <el-input v-model="shipForm.company" placeholder="如：顺丰速运" />
          </el-form-item>
          <el-form-item label="运单号" required>
            <el-input v-model="shipForm.trackingNo" placeholder="请输入快递运单号" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="shipVisible = false">取消</el-button>
          <el-button type="primary" :loading="shipBusy" :disabled="shipBusy" @click="submitShip">提交退货物流</el-button>
        </template>
      </el-dialog>
    </template>

    <el-empty v-else-if="!loading" description="售后单不存在">
      <el-button type="primary" @click="router.push('/after-sales')">返回我的售后</el-button>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { AFTER_SALE_STATUS, AFTER_SALE_TYPE, ApiError, formatTime } from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'

interface AfterSaleDetail {
  afterSaleNo: string
  orderNo: string
  spuName: string
  skuName: string
  skuImage?: string | null
  quantity: number
  shopName: string
  type: string
  refundAmount: string
  status: string
  reason: string
  description: string | null
  images?: string[]
  rejectReason: string | null
  returnCompany: string | null
  returnTrackingNo: string | null
  createdAt?: string
}

const route = useRoute()
const router = useRouter()
const detail = ref<AfterSaleDetail | null>(null)
const loading = ref(false)
const shipVisible = ref(false)
const shipBusy = ref(false)
const cancelBusy = ref(false)
const shipForm = reactive({ company: '', trackingNo: '' })

const isClosed = computed(() => {
  const s = detail.value?.status
  return s === 'REJECTED' || s === 'CANCELLED'
})
const stepActive = computed(() => {
  const s = detail.value?.status
  if (s === 'APPLYING') return 1
  if (s === 'RETURNING') return 2
  if (s === 'REFUNDED') return 4
  return 0
})
const statusTitle = computed(() => {
  switch (detail.value?.status) {
    case 'APPLYING':
      return '等待商家处理'
    case 'RETURNING':
      return detail.value?.returnTrackingNo ? '商品已寄回，等待商家确认收货' : '请寄回退货商品'
    case 'REFUNDED':
      return '退款已完成'
    case 'REJECTED':
      return '申请被拒绝'
    case 'CANCELLED':
      return '申请已撤销'
    default:
      return '售后处理中'
  }
})

function tagType(s: string) {
  if (s === 'REFUNDED') return 'success'
  if (s === 'REJECTED') return 'danger'
  if (s === 'CANCELLED') return 'info'
  return 'warning'
}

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
  if (cancelBusy.value) {
    return
  }
  try {
    await ElMessageBox.confirm('确认撤销该售后申请？', '提示', { type: 'warning' })
  } catch {
    return
  }
  cancelBusy.value = true
  try {
    await http.post(`/after-sales/${route.params.no}/cancel`)
    ElMessage.success('已撤销')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  } finally {
    cancelBusy.value = false
  }
}

function openShip() {
  shipForm.company = detail.value?.returnCompany ?? ''
  shipForm.trackingNo = detail.value?.returnTrackingNo ?? ''
  shipVisible.value = true
}

async function submitShip() {
  if (shipBusy.value) {
    return
  }
  const company = shipForm.company.trim()
  const trackingNo = shipForm.trackingNo.trim()
  if (!company || !trackingNo) {
    ElMessage.warning('请填写物流公司和运单号')
    return
  }
  shipBusy.value = true
  try {
    await http.post(`/after-sales/${route.params.no}/return-shipment`, { company, trackingNo })
    ElMessage.success('退货物流已提交')
    shipVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '提交失败')
  } finally {
    shipBusy.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.as-hero {
  border-top: 2px solid var(--brand);
}

.as-hero-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 14px;
}

.as-status-title {
  font-size: var(--font-lg);
  font-weight: 700;
  color: var(--color-text);
}

.as-no {
  margin-top: 2px;
  font-size: var(--font-xs);
}

.as-steps {
  padding: 6px 0 2px;
}

.as-product {
  display: flex;
  align-items: center;
  gap: 12px;
}

.as-thumb {
  width: 60px;
  height: 60px;
  flex-shrink: 0;
  border-radius: var(--radius-md);
  overflow: hidden;
  background: var(--brand-light);
  color: var(--brand);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
}

.as-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.as-product-info {
  flex: 1;
  min-width: 0;
}

.as-name {
  font-weight: 600;
}

.as-refund {
  text-align: right;
  flex-shrink: 0;
}

.as-refund .price {
  font-size: var(--font-lg);
}

.info-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 7px 0;
  border-bottom: 1px solid var(--color-border);
  font-size: var(--font-sm);
}

.info-row:last-child {
  border-bottom: none;
}

.info-row > span:last-child {
  text-align: right;
  word-break: break-word;
}

.info-block {
  padding-top: 8px;
}

.as-images {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 6px;
}

.as-image {
  width: 72px;
  height: 72px;
  border-radius: var(--radius-md);
  cursor: zoom-in;
  border: 1px solid var(--color-border);
}

.reject-text {
  color: var(--color-error);
}

.as-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

@media (max-width: 767px) {
  .as-product {
    flex-wrap: wrap;
  }

  .as-refund {
    width: 100%;
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding-top: 8px;
    border-top: 1px dashed var(--color-border);
  }

  .as-actions {
    position: sticky;
    bottom: calc(var(--tabbar-height) + 8px);
    background: var(--color-surface);
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    padding: 8px;
  }
}
</style>
