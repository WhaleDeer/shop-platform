<template>
  <div class="page" v-loading="loading">
    <template v-if="order">
      <div class="crumb">
        <router-link to="/orders">我的订单</router-link>
        <AppIcon name="chev" />
        <span>订单详情</span>
      </div>

      <div class="card section od-hero">
        <div class="status-row">
          <span class="status-pill" :class="statusClass(order.status)">{{ ORDER_STATUS[order.status] ?? order.status }}</span>
          <span class="muted">订单号：{{ order.orderNo }}</span>
        </div>
        <div v-if="order.shipment" class="shipment">
          <AppIcon name="check" />物流：{{ order.shipment.logisticsCompanyName }} · 运单号 {{ order.shipment.trackingNo }}
        </div>
        <div class="address">
          <AppIcon name="loc" />
          <span>收货地址：{{ order.receiverName }} {{ order.receiverPhone }} {{ order.receiverProvince }}{{ order.receiverCity }}{{ order.receiverDistrict }}{{ order.receiverDetail }}</span>
        </div>
      </div>

      <div class="card section">
        <div class="section-title">
          <router-link :to="`/shop/${order.merchantId}`" class="shop-title-link">{{ order.shopName }}</router-link>
        </div>
        <div v-for="it in order.items ?? []" :key="it.id" class="od-item">
          <div class="item-thumb">
            <router-link :to="`/product/${it.spuId}`">
              <img v-if="it.skuImage" :src="it.skuImage" :alt="it.spuName">
              <span v-else>{{ it.spuName.slice(0, 2) }}</span>
            </router-link>
          </div>
          <div class="item-main">
            <div class="item-name"><router-link :to="`/product/${it.spuId}`">{{ it.spuName }}</router-link>（{{ it.skuName }}）</div>
            <div class="muted item-meta">¥{{ it.unitPrice }} × {{ it.quantity }}</div>
            <div v-if="Number(it.refundedAmount) > 0" class="muted item-meta">已退款 ¥{{ it.refundedAmount }}</div>
          </div>
          <div class="item-ops">
            <div class="item-pay">¥{{ it.payAmount }}</div>
            <div class="ops-btns">
              <el-button v-if="it.canReview" size="small" type="primary" plain @click="openReview(it)">评价</el-button>
              <el-button v-if="it.canAfterSale" size="small" @click="openAfterSale(it)">申请售后</el-button>
            </div>
          </div>
        </div>
        <div class="amounts">
          <div class="amount-row"><span class="muted">商品金额</span><span>¥{{ order.itemAmount }}</span></div>
          <div v-if="Number(order.promotionReduce) > 0" class="amount-row">
            <span class="muted">满减优惠</span><span class="discount">-¥{{ order.promotionReduce }}</span>
          </div>
          <div v-if="Number(order.couponDiscount) > 0" class="amount-row">
            <span class="muted">优惠券</span><span class="discount">-¥{{ order.couponDiscount }}</span>
          </div>
          <div class="amount-row total-row"><span>实付</span><span class="price">¥{{ order.payAmount }}</span></div>
          <div v-if="Number(order.refundAmount) > 0" class="amount-row">
            <span class="muted">已退款</span><span>¥{{ order.refundAmount }}</span>
          </div>
        </div>
      </div>

      <div v-if="order.canCancel || order.canPay || order.canConfirm" class="card section actions">
        <el-button v-if="order.canCancel" @click="cancel">取消订单</el-button>
        <el-button v-if="order.canPay" type="primary" @click="goPay">去支付</el-button>
        <el-button v-if="order.canConfirm" type="success" @click="confirmReceive">确认收货</el-button>
      </div>

      <div v-if="(order.afterSales ?? []).length" class="card section">
        <div class="section-title">售后记录</div>
        <div
          v-for="a in order.afterSales"
          :key="a.id"
          class="after-sale-row"
          @click="router.push(`/after-sales/${a.afterSaleNo}`)"
        >
          <span>{{ AFTER_SALE_TYPE[a.type] ?? a.type }}</span>
          <span class="muted">{{ AFTER_SALE_STATUS[a.status] ?? a.status }}</span>
          <span class="as-amount">¥{{ a.refundAmount }}</span>
          <AppIcon name="chev" class="as-arrow" />
        </div>
      </div>

      <div class="card section actions">
        <el-button :loading="rebuyLoading" @click="rebuy">再次购买</el-button>
        <span class="muted" style="font-size: 12px">按下单时的规格重新加入购物车，已下架或售罄的商品会跳过</span>
      </div>

      <div class="card section">
        <div class="section-title">订单动态</div>
        <el-timeline>
          <el-timeline-item v-for="log in order.statusLogs ?? []" :key="log.id" :timestamp="formatTime(log.createdAt)">
            {{ log.remark || (ORDER_STATUS[log.toStatus] ?? log.toStatus) }}
          </el-timeline-item>
        </el-timeline>
      </div>

      <el-dialog v-model="reviewVisible" title="发表评价" width="92%" style="max-width: 420px">
        <el-form label-position="top">
          <el-form-item label="评分">
            <el-rate v-model="reviewForm.rating" />
          </el-form-item>
          <el-form-item label="评价内容">
            <el-input v-model="reviewForm.content" type="textarea" :rows="3" placeholder="说说使用感受" />
          </el-form-item>
          <el-form-item label="评价图片">
            <ImageUploader v-model="reviewForm.images" multiple :max="6" trigger-text="上传图片" tip="最多 6 张，单张不超过 5MB" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="reviewVisible = false">取消</el-button>
          <el-button type="primary" :loading="reviewSubmitting" :disabled="reviewSubmitting" @click="submitReview">提交评价</el-button>
        </template>
      </el-dialog>

      <el-dialog v-model="afterSaleVisible" title="申请售后" width="92%" style="max-width: 420px">
        <el-form label-position="top">
          <el-form-item label="售后类型">
            <el-radio-group v-model="afterSaleForm.type">
              <el-radio label="REFUND_ONLY" :disabled="order.status !== 'PAID'">仅退款</el-radio>
              <el-radio label="RETURN_REFUND" :disabled="order.status === 'PAID'">退货退款</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="原因">
            <el-input v-model="afterSaleForm.reason" placeholder="请填写售后原因" />
          </el-form-item>
          <el-form-item label="说明">
            <el-input v-model="afterSaleForm.description" type="textarea" :rows="2" />
          </el-form-item>
          <el-form-item label="凭证图片">
            <ImageUploader v-model="afterSaleForm.images" multiple :max="6" trigger-text="上传图片" tip="最多 6 张，单张不超过 5MB" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="afterSaleVisible = false">取消</el-button>
          <el-button type="primary" :loading="afterSaleSubmitting" :disabled="afterSaleSubmitting" @click="submitAfterSale">提交申请</el-button>
        </template>
      </el-dialog>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  AFTER_SALE_STATUS,
  AFTER_SALE_TYPE,
  ApiError,
  ORDER_STATUS,
  formatTime,
  type OrderDetail,
  type OrderItem,
} from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'
import ImageUploader from '@/components/ImageUploader.vue'

const route = useRoute()
const router = useRouter()
const order = ref<OrderDetail | null>(null)
const loading = ref(false)
const rebuyLoading = ref(false)
const reviewVisible = ref(false)
const reviewSubmitting = ref(false)
const reviewTarget = ref<OrderItem | null>(null)
const reviewForm = reactive({ rating: 5, content: '', images: [] as string[] })
const afterSaleVisible = ref(false)
const afterSaleSubmitting = ref(false)
const afterSaleTarget = ref<OrderItem | null>(null)
const afterSaleForm = reactive({ type: 'RETURN_REFUND', reason: '', description: '', images: [] as string[] })

function statusClass(s: string) {
  if (s === 'CANCELLED' || s === 'REFUNDED') {
    return 'closed'
  }
  if (s === 'PENDING_PAY') {
    return 'pending'
  }
  if (s === 'COMPLETED') {
    return 'done'
  }
  return 'shipping'
}

async function load() {
  loading.value = true
  try {
    order.value = await http.get<OrderDetail>(`/orders/${route.params.orderNo}`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function cancel() {
  try {
    await ElMessageBox.confirm('确认取消该订单？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/orders/${order.value?.orderNo}/cancel`)
    ElMessage.success('已取消')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

function goPay() {
  if (order.value) {
    router.push(`/pay/${order.value.orderNo}`)
  }
}

async function rebuy() {
  if (!order.value || rebuyLoading.value) {
    return
  }
  rebuyLoading.value = true
  try {
    let added = 0
    const failed: string[] = []
    for (const it of order.value.items ?? []) {
      try {
        await http.post('/cart/items', { skuId: it.skuId, quantity: 1 })
        added++
      } catch {
        failed.push(it.spuName)
      }
    }
    if (!added) {
      ElMessage.warning('商品已下架或库存不足，暂无法再次购买')
      return
    }
    ElMessage.success(failed.length ? `已加入购物车 ${added} 件，${failed.length} 件不可购买：${failed.join('、')}` : '已加入购物车')
    await router.push('/cart')
  } finally {
    rebuyLoading.value = false
  }
}

async function confirmReceive() {
  try {
    await ElMessageBox.confirm('确认已收到商品？', '提示', { type: 'info' })
  } catch {
    return
  }
  try {
    await http.post(`/orders/${order.value?.orderNo}/confirm-receive`)
    ElMessage.success('已确认收货')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

function openReview(item: OrderItem) {
  reviewTarget.value = item
  reviewForm.rating = 5
  reviewForm.content = ''
  reviewForm.images = []
  reviewVisible.value = true
}

async function submitReview() {
  if (!reviewTarget.value || !order.value || reviewSubmitting.value) {
    return
  }
  reviewSubmitting.value = true
  try {
    await http.post(`/orders/${order.value.orderNo}/items/${reviewTarget.value.id}/review`, {
      rating: reviewForm.rating,
      content: reviewForm.content,
      images: reviewForm.images
    })
    ElMessage.success('评价成功')
    reviewVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '评价失败')
  } finally {
    reviewSubmitting.value = false
  }
}

function openAfterSale(item: OrderItem) {
  afterSaleTarget.value = item
  afterSaleForm.type = order.value?.status === 'PAID' ? 'REFUND_ONLY' : 'RETURN_REFUND'
  afterSaleForm.reason = ''
  afterSaleForm.description = ''
  afterSaleForm.images = []
  afterSaleVisible.value = true
}

async function submitAfterSale() {
  if (!afterSaleTarget.value || afterSaleSubmitting.value) {
    return
  }
  if (!afterSaleForm.reason.trim()) {
    ElMessage.warning('请填写售后原因')
    return
  }
  afterSaleSubmitting.value = true
  try {
    const data = await http.post<{ afterSaleNo: string }>('/after-sales', {
      orderItemId: afterSaleTarget.value.id,
      type: afterSaleForm.type,
      reason: afterSaleForm.reason.trim(),
      description: afterSaleForm.description.trim() || undefined,
      images: afterSaleForm.images,
    })
    ElMessage.success('售后申请已提交')
    afterSaleVisible.value = false
    await router.push(`/after-sales/${data.afterSaleNo}`)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '提交失败')
  } finally {
    afterSaleSubmitting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.od-hero {
  border-top: 2px solid var(--brand);
}

.status-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  font-size: var(--font-xs);
}

.status-pill {
  display: inline-flex;
  align-items: center;
  padding: 3px 10px;
  border-radius: var(--radius-pill);
  font-size: var(--font-xs);
  font-weight: 700;
}

.status-pill.pending {
  color: var(--color-warning);
  background: rgba(217, 119, 6, 0.1);
}

.status-pill.shipping {
  color: var(--brand);
  background: var(--brand-light);
}

.status-pill.done {
  color: var(--color-success);
  background: rgba(22, 163, 74, 0.1);
}

.status-pill.closed {
  color: var(--color-muted);
  background: var(--surface-muted);
}

.shipment {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 9px;
  font-size: var(--font-sm);
  color: var(--color-success);
}

.address {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  margin-top: 7px;
  font-size: var(--font-sm);
  line-height: 1.6;
  color: var(--text-2);
}

.address .app-icon {
  margin-top: 3px;
  color: var(--brand);
}

.od-item {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 0;
  border-top: 1px dashed var(--color-border);
}

.od-item:first-of-type {
  border-top: 0;
  padding-top: 0;
}

.item-thumb {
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

.item-thumb a {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
}

.item-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.item-main {
  flex: 1;
  min-width: 0;
}

.item-name {
  font-size: var(--font-sm);
  line-height: 1.5;
}

.item-name a:hover,
.shop-title-link:hover {
  color: var(--brand);
}

.item-meta {
  margin-top: 2px;
  font-size: var(--font-xs);
}

.item-ops {
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 6px;
}

.item-pay {
  font-size: var(--font-sm);
  font-weight: 700;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}

.ops-btns {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 5px;
}

.amounts {
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px solid var(--color-border);
}

.amount-row {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 3px 0;
  font-size: var(--font-xs);
}

.amount-row > span:last-child {
  font-variant-numeric: tabular-nums;
}

.amount-row .discount {
  color: var(--brand);
}

.total-row {
  margin-top: 4px;
  padding-top: 8px;
  border-top: 1px solid var(--color-border);
  font-size: var(--font-sm);
  font-weight: 600;
}

.total-row .price {
  font-size: 18px;
  font-weight: 800;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.after-sale-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 0;
  border-top: 1px dashed var(--color-border);
  font-size: var(--font-sm);
  cursor: pointer;
}

.after-sale-row:first-of-type {
  border-top: 0;
  padding-top: 0;
}

.after-sale-row:hover {
  color: var(--brand);
}

.as-amount {
  margin-left: auto;
  color: var(--brand);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.as-arrow {
  font-size: 11px;
  color: var(--text-4);
}
</style>
