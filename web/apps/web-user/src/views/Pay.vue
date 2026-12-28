<template>
  <div class="page pay-page" v-loading="loading">
    <div class="page-head">
      <h2>收银台</h2>
      <span>{{ isBatch ? `本次共 ${orders.length} 笔订单` : '选择支付方式完成付款' }}</span>
    </div>
    <div class="crumb">
      <router-link to="/orders">我的订单</router-link>
      <AppIcon name="chev" />
      <template v-if="!isBatch && order">
        <router-link :to="`/orders/${order.orderNo}`">订单详情</router-link>
        <AppIcon name="chev" />
      </template>
      <span>收银台</span>
    </div>

    <template v-if="isBatch">
      <div class="card section pay-hero">
        <div class="pay-hero-main">
          <div class="muted">待支付合计（本次共 {{ orders.length }} 笔订单）</div>
          <div class="pay-amount"><small>¥</small>{{ batchTotal }}</div>
          <div class="pay-meta muted">共 {{ batchItemCount }} 件商品 · {{ pendingOrders.length }} 笔待支付</div>
        </div>
        <div class="pay-countdown" :class="{ expired }">
          <AppIcon name="clock" />
          <div>
            <div class="muted">{{ expired ? '已超过支付时限' : '最早支付截止倒计时' }}</div>
            <div class="countdown">{{ expired ? '00:00' : countdownText }}</div>
          </div>
        </div>
      </div>

      <template v-if="!hasBatchPayments">
        <div class="card section">
          <div class="section-title">选择支付方式</div>
          <div class="channels">
            <button
              type="button"
              class="channel"
              :class="{ active: channel === 'BALANCE', disabled: !balanceEnough }"
              :disabled="!balanceEnough"
              @click="channel = 'BALANCE'"
            >
              <span class="ch-name">余额支付</span>
              <span class="ch-desc">钱包可用 ¥{{ balance }}</span>
              <span v-if="!balanceEnough" class="ch-tip">余额不足</span>
              <span v-else-if="channel === 'BALANCE'" class="ch-check"><AppIcon name="check" /></span>
            </button>
            <button type="button" class="channel" :class="{ active: channel === 'SIM_ALIPAY' }" @click="channel = 'SIM_ALIPAY'">
              <span class="ch-name">模拟支付宝</span>
              <span class="ch-desc">逐笔跳转模拟收银台完成支付</span>
              <span v-if="channel === 'SIM_ALIPAY'" class="ch-check"><AppIcon name="check" /></span>
            </button>
            <button type="button" class="channel" :class="{ active: channel === 'SIM_WECHAT' }" @click="channel = 'SIM_WECHAT'">
              <span class="ch-name">模拟微信支付</span>
              <span class="ch-desc">逐笔跳转模拟收银台完成支付</span>
              <span v-if="channel === 'SIM_WECHAT'" class="ch-check"><AppIcon name="check" /></span>
            </button>
          </div>
          <el-alert
            v-if="expired"
            type="warning"
            :closable="false"
            show-icon
            title="订单已超过支付时限，请返回订单列表取消后重新下单"
            style="margin-top: 12px"
          />
          <div class="actions">
            <el-button type="primary" size="large" :loading="paying" :disabled="expired || paying || !pendingOrders.length" @click="payBatch">
              立即支付全部 ¥{{ batchTotal }}
            </el-button>
            <el-button size="large" @click="router.push('/orders')">稍后支付</el-button>
          </div>
        </div>
      </template>

      <template v-else>
        <div class="card section sim-cashier">
          <div class="section-title">模拟收银台（批量）</div>
          <div class="batch-pay-list">
            <div v-for="o in orders" :key="o.orderNo" class="batch-pay-row">
              <div class="batch-pay-info">
                <div>
                  <strong>{{ o.shopName }}</strong>
                  <span class="muted batch-order-no"> {{ o.orderNo }}</span>
                </div>
                <div class="muted batch-pay-meta">
                  <template v-if="batchPayments[o.orderNo]?.paymentNo">
                    支付单号 {{ batchPayments[o.orderNo].paymentNo }} ·
                  </template>
                  应付 <span class="price">¥{{ o.payAmount }}</span>
                </div>
              </div>
              <div class="batch-pay-ops">
                <el-tag :type="batchTagType(batchPayments[o.orderNo]?.status)">
                  {{
                    batchPayments[o.orderNo]
                      ? (PAYMENT_STATUS[batchPayments[o.orderNo].status] ?? batchPayments[o.orderNo].status)
                      : (ORDER_STATUS[o.status] ?? o.status)
                  }}
                </el-tag>
                <template v-if="batchPayments[o.orderNo]?.status === 'PENDING'">
                  <el-button
                    type="success"
                    size="small"
                    :loading="batchPayments[o.orderNo].busy"
                    :disabled="batchSimBusy"
                    @click="onSimulateOne(o.orderNo, 'SUCCESS')"
                  >
                    模拟支付成功
                  </el-button>
                  <el-button
                    type="danger"
                    size="small"
                    :loading="batchPayments[o.orderNo].busy"
                    :disabled="batchSimBusy"
                    @click="onSimulateOne(o.orderNo, 'FAIL')"
                  >
                    模拟支付失败
                  </el-button>
                </template>
                <el-button
                  v-else-if="batchPayments[o.orderNo]?.status === 'FAILED'"
                  size="small"
                  type="primary"
                  :loading="batchPayments[o.orderNo].busy"
                  @click="retryBatchPayment(o)"
                >
                  重新支付
                </el-button>
              </div>
            </div>
          </div>
          <div class="actions">
            <el-button
              type="success"
              size="large"
              :loading="batchSimBusy"
              :disabled="batchSimBusy || !batchPendingCount"
              @click="simulateAllBatch"
            >
              全部模拟支付成功
            </el-button>
          </div>
          <div v-if="batchPendingCount" class="muted polling-hint">逐笔调用模拟支付并轮询结果，全部成功后自动返回订单列表…</div>
        </div>
      </template>

      <div class="card section">
        <div class="section-title">本次订单</div>
        <div v-for="o in orders" :key="o.orderNo" class="batch-order">
          <div class="batch-order-head">
            <router-link :to="`/orders/${o.orderNo}`" class="batch-order-no">{{ o.orderNo }}</router-link>
            <span class="muted">{{ o.shopName }}</span>
            <el-tag size="small" :type="o.status === 'PENDING_PAY' ? 'warning' : 'success'">
              {{ ORDER_STATUS[o.status] ?? o.status }}
            </el-tag>
            <span class="price batch-order-amt">¥{{ o.payAmount }}</span>
          </div>
          <div v-for="it in o.items ?? []" :key="it.id" class="pay-item">
            <div class="pay-item-img">
              <img v-if="it.skuImage" :src="it.skuImage" :alt="it.spuName">
              <span v-else>{{ it.spuName.slice(0, 2) }}</span>
            </div>
            <div class="pay-item-info">
              <div class="pay-item-name">{{ it.spuName }}</div>
              <div class="muted">{{ it.skuName }} × {{ it.quantity }}</div>
            </div>
            <div class="price">¥{{ it.payAmount }}</div>
          </div>
          <div class="batch-order-meta muted">共 {{ orderQuantity(o) }} 件商品</div>
        </div>
      </div>
    </template>

    <template v-else-if="order">
      <div class="card section pay-hero">
        <div class="pay-hero-main">
          <div class="muted">待支付金额</div>
          <div class="pay-amount"><small>¥</small>{{ order.payAmount }}</div>
          <div class="pay-meta muted">订单号 {{ order.orderNo }} · {{ order.shopName }}</div>
        </div>
        <div class="pay-countdown" :class="{ expired }">
          <AppIcon name="clock" />
          <div>
            <div class="muted">{{ expired ? '已超过支付时限' : '支付剩余时间' }}</div>
            <div class="countdown">{{ expired ? '00:00' : countdownText }}</div>
          </div>
        </div>
      </div>

      <template v-if="!paymentNo">
        <div class="card section">
          <div class="section-title">选择支付方式</div>
          <div class="channels">
            <button
              type="button"
              class="channel"
              :class="{ active: channel === 'BALANCE', disabled: !balanceEnough }"
              :disabled="!balanceEnough"
              @click="channel = 'BALANCE'"
            >
              <span class="ch-name">余额支付</span>
              <span class="ch-desc">钱包可用 ¥{{ balance }}</span>
              <span v-if="!balanceEnough" class="ch-tip">余额不足</span>
              <span v-else-if="channel === 'BALANCE'" class="ch-check"><AppIcon name="check" /></span>
            </button>
            <button type="button" class="channel" :class="{ active: channel === 'SIM_ALIPAY' }" @click="channel = 'SIM_ALIPAY'">
              <span class="ch-name">模拟支付宝</span>
              <span class="ch-desc">跳转模拟收银台完成支付</span>
              <span v-if="channel === 'SIM_ALIPAY'" class="ch-check"><AppIcon name="check" /></span>
            </button>
            <button type="button" class="channel" :class="{ active: channel === 'SIM_WECHAT' }" @click="channel = 'SIM_WECHAT'">
              <span class="ch-name">模拟微信支付</span>
              <span class="ch-desc">跳转模拟收银台完成支付</span>
              <span v-if="channel === 'SIM_WECHAT'" class="ch-check"><AppIcon name="check" /></span>
            </button>
          </div>
          <el-alert
            v-if="expired"
            type="warning"
            :closable="false"
            show-icon
            title="订单已超过支付时限，请返回订单详情取消后重新下单"
            style="margin-top: 12px"
          />
          <div class="actions">
            <el-button type="primary" size="large" :loading="paying" :disabled="expired || paying" @click="pay">
              立即支付 ¥{{ order.payAmount }}
            </el-button>
            <el-button size="large" @click="router.push(`/orders/${order.orderNo}`)">稍后支付</el-button>
          </div>
        </div>

        <div class="card section">
          <div class="section-title">订单商品</div>
          <div v-for="it in order.items ?? []" :key="it.id" class="pay-item">
            <div class="pay-item-img">
              <img v-if="it.skuImage" :src="it.skuImage" :alt="it.spuName">
              <span v-else>{{ it.spuName.slice(0, 2) }}</span>
            </div>
            <div class="pay-item-info">
              <div class="pay-item-name">{{ it.spuName }}</div>
              <div class="muted">{{ it.skuName }} × {{ it.quantity }}</div>
            </div>
            <div class="price">¥{{ it.payAmount }}</div>
          </div>
          <div class="pay-total">
            <span class="muted">共 {{ totalQuantity }} 件商品</span>
            <span>应付 <strong class="price">¥{{ order.payAmount }}</strong></span>
          </div>
        </div>
      </template>

      <template v-else>
        <div class="card section sim-cashier">
          <div class="section-title">模拟收银台</div>
          <div class="sim-panel">
            <div class="row"><span class="muted">支付单号</span><span>{{ paymentNo }}</span></div>
            <div class="row"><span class="muted">支付方式</span><span>{{ channelLabel }}</span></div>
            <div class="row"><span class="muted">金额</span><span class="price big">¥{{ order.payAmount }}</span></div>
            <div class="row">
              <span class="muted">状态</span>
              <el-tag :type="paymentStatus === 'SUCCESS' ? 'success' : paymentStatus === 'FAILED' ? 'danger' : 'warning'">
                {{ PAYMENT_STATUS[paymentStatus] ?? paymentStatus }}
              </el-tag>
            </div>
          </div>
          <div class="actions">
            <el-button type="success" size="large" :loading="simBusy" :disabled="paymentStatus !== 'PENDING'" @click="simulate('SUCCESS')">模拟支付成功</el-button>
            <el-button type="danger" size="large" :loading="simBusy" :disabled="paymentStatus !== 'PENDING'" @click="simulate('FAIL')">模拟支付失败</el-button>
          </div>
          <div v-if="paymentStatus === 'FAILED'" class="failed-hint">
            <span class="muted">支付失败，可重新选择支付方式发起支付。</span>
            <el-button type="primary" @click="resetPayment">重新支付</el-button>
          </div>
          <div v-if="paymentStatus === 'PENDING'" class="muted polling-hint">正在等待支付结果，请在上方完成模拟支付…</div>
        </div>
      </template>
    </template>

    <el-empty v-else-if="!loading" description="订单不存在或已被删除">
      <el-button type="primary" @click="router.push('/orders')">返回我的订单</el-button>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, ORDER_STATUS, PAYMENT_STATUS, type OrderDetail } from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'

interface PayResult {
  paymentNo: string
  amount?: string
  status: string
  orderStatus: string
  expireAt?: string
}

interface BatchPayment {
  paymentNo: string
  status: string
  busy: boolean
}

type TagType = 'success' | 'warning' | 'info' | 'danger'

const route = useRoute()
const router = useRouter()
const mode = ref<'single' | 'batch'>('single')
const isBatch = computed(() => mode.value === 'batch')
const order = ref<OrderDetail | null>(null)
const orders = ref<OrderDetail[]>([])
const batchPayments = ref<Record<string, BatchPayment>>({})
const loading = ref(false)
const paying = ref(false)
const simBusy = ref(false)
const batchSimBusy = ref(false)
const channel = ref('SIM_ALIPAY')
const paymentNo = ref('')
const paymentStatus = ref('PENDING')
const balance = ref('0.00')
const now = ref(Date.now())
let clock: ReturnType<typeof setInterval> | null = null
let pollTimer: ReturnType<typeof setInterval> | null = null

const pendingOrders = computed(() => orders.value.filter((o) => o.status === 'PENDING_PAY'))
const batchTotal = computed(() => pendingOrders.value
  .reduce((sum, o) => sum + Number(o.payAmount), 0).toFixed(2))
const batchItemCount = computed(() => pendingOrders.value
  .reduce((sum, o) => sum + orderQuantity(o), 0))
const hasBatchPayments = computed(() => isBatch.value && Object.keys(batchPayments.value).length > 0)
const batchPendingCount = computed(() => orders.value
  .filter((o) => batchPayments.value[o.orderNo]?.status === 'PENDING').length)

const expireAt = computed(() => {
  if (isBatch.value) {
    const list = pendingOrders.value.length ? pendingOrders.value : orders.value
    if (!list.length) {
      return 0
    }
    return Math.min(...list.map((o) => (o.payExpireAt
      ? new Date(o.payExpireAt).getTime()
      : new Date(o.createdAt).getTime() + 30 * 60 * 1000)))
  }
  if (!order.value) {
    return 0
  }
  if (order.value.payExpireAt) {
    return new Date(order.value.payExpireAt).getTime()
  }
  return new Date(order.value.createdAt).getTime() + 30 * 60 * 1000
})
const remainSeconds = computed(() => Math.max(0, Math.floor((expireAt.value - now.value) / 1000)))
const expired = computed(() => remainSeconds.value <= 0)
const countdownText = computed(() => {
  const s = remainSeconds.value
  const m = Math.floor(s / 60)
  const r = s % 60
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`
})
const balanceEnough = computed(() => Number(balance.value) >= Number(isBatch.value
  ? batchTotal.value
  : order.value?.payAmount ?? 0))
const totalQuantity = computed(() => (order.value?.items ?? []).reduce((sum, item) => sum + item.quantity, 0))
const channelLabel = computed(() => {
  if (channel.value === 'BALANCE') return '余额支付'
  if (channel.value === 'SIM_WECHAT') return '模拟微信支付'
  return '模拟支付宝'
})

function orderQuantity(o: OrderDetail) {
  return (o.items ?? []).reduce((sum, item) => sum + item.quantity, 0)
}

function batchTagType(status?: string): TagType {
  if (!status) {
    return 'info'
  }
  if (status === 'SUCCESS') {
    return 'success'
  }
  if (status === 'FAILED' || status === 'CLOSED') {
    return 'danger'
  }
  return 'warning'
}

async function loadWallet() {
  try {
    const wallet = await http.get<{ balance: string }>('/user/wallet')
    balance.value = wallet.balance
  } catch {
    // 钱包余额加载失败不阻塞收银台
  }
}

async function load() {
  loading.value = true
  stopPolling()
  resetPayment()
  batchPayments.value = {}
  const singleNo = typeof route.params.orderNo === 'string' ? route.params.orderNo : ''
  if (!singleNo) {
    const raw = typeof route.query.orderNos === 'string' ? route.query.orderNos : ''
    const nos = [...new Set(raw.split(',').map((item) => item.trim()).filter(Boolean))]
    if (!nos.length) {
      mode.value = 'single'
      order.value = null
      orders.value = []
      loading.value = false
      return
    }
    try {
      const loaded = await Promise.all(nos.map((no) => http.get<OrderDetail>(`/orders/${no}`)))
      const pending = loaded.filter((o) => o.status === 'PENDING_PAY')
      if (!pending.length) {
        ElMessage.info('订单当前无需支付')
        await router.replace('/orders')
        return
      }
      if (pending.length === 1) {
        mode.value = 'single'
        orders.value = []
        order.value = pending[0]
        await loadWallet()
        return
      }
      mode.value = 'batch'
      order.value = null
      orders.value = pending
      await loadWallet()
    } catch (e) {
      mode.value = 'batch'
      order.value = null
      orders.value = []
      ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
    } finally {
      loading.value = false
    }
    return
  }
  mode.value = 'single'
  orders.value = []
  try {
    const o = await http.get<OrderDetail>(`/orders/${singleNo}`)
    order.value = o
    if (o.status !== 'PENDING_PAY') {
      ElMessage.info('订单当前无需支付')
      await router.replace(`/orders/${o.orderNo}`)
      return
    }
    await loadWallet()
  } catch (e) {
    order.value = null
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function refreshOrders() {
  const results = await Promise.allSettled(orders.value.map((o) => http.get<OrderDetail>(`/orders/${o.orderNo}`)))
  orders.value = orders.value.map((o, index) => {
    const result = results[index]
    return result.status === 'fulfilled' ? result.value : o
  })
}

function checkBatchPaid() {
  if (isBatch.value && orders.value.length && pendingOrders.value.length === 0) {
    ElMessage.success('支付成功')
    router.replace('/orders')
    return true
  }
  return false
}

async function pay() {
  if (!order.value || paying.value || expired.value) {
    return
  }
  paying.value = true
  try {
    const res = await http.post<PayResult>(`/pay/order/${order.value.orderNo}`, { channel: channel.value })
    if (res.status === 'SUCCESS') {
      ElMessage.success('支付成功')
      await router.replace(`/orders/${order.value.orderNo}`)
      return
    }
    paymentNo.value = res.paymentNo
    paymentStatus.value = 'PENDING'
    startPolling()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '发起支付失败')
  } finally {
    paying.value = false
  }
}

async function createBatchPayment(target: OrderDetail, payChannel: string) {
  const previous = batchPayments.value[target.orderNo]
  if (previous) {
    batchPayments.value = { ...batchPayments.value, [target.orderNo]: { ...previous, busy: true } }
  }
  try {
    const res = await http.post<PayResult>(`/pay/order/${target.orderNo}`, { channel: payChannel })
    if (res.status === 'SUCCESS') {
      batchPayments.value = {
        ...batchPayments.value,
        [target.orderNo]: { paymentNo: res.paymentNo ?? '', status: 'SUCCESS', busy: false },
      }
      await refreshOrders()
      return
    }
    batchPayments.value = {
      ...batchPayments.value,
      [target.orderNo]: { paymentNo: res.paymentNo, status: res.status || 'PENDING', busy: false },
    }
  } catch (e) {
    ElMessage.error(`${target.orderNo}：${e instanceof ApiError ? e.message : '发起支付失败'}`)
    batchPayments.value = {
      ...batchPayments.value,
      [target.orderNo]: {
        paymentNo: previous?.paymentNo ?? '',
        status: previous?.status === 'PENDING' ? 'PENDING' : 'FAILED',
        busy: false,
      },
    }
  }
}

async function payBatch() {
  if (paying.value || expired.value) {
    return
  }
  const targets = pendingOrders.value
  if (!targets.length) {
    return
  }
  if (channel.value === 'BALANCE' && !balanceEnough.value) {
    ElMessage.warning('余额不足')
    return
  }
  paying.value = true
  try {
    if (channel.value === 'BALANCE') {
      const failed: string[] = []
      for (const target of targets) {
        try {
          const res = await http.post<PayResult>(`/pay/order/${target.orderNo}`, { channel: 'BALANCE' })
          if (res.status !== 'SUCCESS') {
            failed.push(target.orderNo)
          }
        } catch (e) {
          failed.push(target.orderNo)
          ElMessage.error(`${target.orderNo}：${e instanceof ApiError ? e.message : '支付失败'}`)
        }
      }
      await refreshOrders()
      if (!failed.length) {
        ElMessage.success('支付成功')
        await router.replace('/orders')
      } else {
        ElMessage.warning(`部分订单支付失败：${failed.join('、')}`)
      }
      return
    }
    const payChannel = channel.value
    for (const target of targets) {
      if (batchPayments.value[target.orderNo]?.status === 'PENDING') {
        continue
      }
      await createBatchPayment(target, payChannel)
    }
    await refreshOrders()
    checkBatchPaid()
  } finally {
    paying.value = false
  }
}

async function retryBatchPayment(target: OrderDetail) {
  const payChannel = channel.value === 'BALANCE' ? 'SIM_ALIPAY' : channel.value
  await createBatchPayment(target, payChannel)
}

async function pollPaymentStatus(no: string): Promise<string> {
  for (let i = 0; i < 20; i++) {
    try {
      const p = await http.get<{ status: string }>(`/pay/${no}`)
      if (p.status !== 'PENDING') {
        return p.status
      }
    } catch {
      // 轮询失败忽略，下次重试
    }
    await new Promise((resolve) => setTimeout(resolve, 700))
  }
  return 'PENDING'
}

async function simulateBatch(orderNo: string, result: 'SUCCESS' | 'FAIL') {
  const entry = batchPayments.value[orderNo]
  if (!entry?.paymentNo || entry.busy) {
    return 'NONE'
  }
  batchPayments.value = { ...batchPayments.value, [orderNo]: { ...entry, busy: true } }
  try {
    await http.post('/pay/sim/trades', { bizType: 'PAYMENT', bizNo: entry.paymentNo, result })
    const status = await pollPaymentStatus(entry.paymentNo)
    const current = batchPayments.value[orderNo]
    if (current) {
      batchPayments.value = { ...batchPayments.value, [orderNo]: { ...current, status, busy: false } }
    }
    if (status === 'SUCCESS') {
      await refreshOrders()
      ElMessage.success('支付成功')
    }
    return status
  } catch (e) {
    const current = batchPayments.value[orderNo]
    if (current) {
      batchPayments.value = { ...batchPayments.value, [orderNo]: { ...current, busy: false } }
    }
    ElMessage.error(e instanceof ApiError ? e.message : '模拟支付失败')
    return 'ERROR'
  }
}

async function onSimulateOne(orderNo: string, result: 'SUCCESS' | 'FAIL') {
  const status = await simulateBatch(orderNo, result)
  if (status === 'SUCCESS') {
    checkBatchPaid()
  }
}

async function simulateAllBatch() {
  if (batchSimBusy.value) {
    return
  }
  batchSimBusy.value = true
  try {
    for (const o of [...orders.value]) {
      if (batchPayments.value[o.orderNo]?.status !== 'PENDING') {
        continue
      }
      await simulateBatch(o.orderNo, 'SUCCESS')
    }
    checkBatchPaid()
  } finally {
    batchSimBusy.value = false
  }
}

async function simulate(result: 'SUCCESS' | 'FAIL') {
  if (!paymentNo.value || simBusy.value) {
    return
  }
  simBusy.value = true
  try {
    await http.post('/pay/sim/trades', { bizType: 'PAYMENT', bizNo: paymentNo.value, result })
    startPolling()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '模拟支付失败')
  } finally {
    simBusy.value = false
  }
}

function startPolling() {
  stopPolling()
  pollPayment()
  pollTimer = setInterval(pollPayment, 1500)
}

async function pollPayment() {
  if (!paymentNo.value) {
    return
  }
  try {
    const p = await http.get<{ status: string }>(`/pay/${paymentNo.value}`)
    paymentStatus.value = p.status
    if (p.status === 'SUCCESS') {
      stopPolling()
      ElMessage.success('支付成功')
      if (order.value) {
        await router.replace(`/orders/${order.value.orderNo}`)
      }
    } else if (p.status === 'FAILED' || p.status === 'CLOSED') {
      stopPolling()
    }
  } catch {
    // 轮询失败忽略，下次重试
  }
}

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function resetPayment() {
  stopPolling()
  paymentNo.value = ''
  paymentStatus.value = 'PENDING'
}

watch(() => [route.params.orderNo, route.query.orderNos], () => {
  load()
})

onMounted(() => {
  clock = setInterval(() => {
    now.value = Date.now()
  }, 1000)
  load()
})

onUnmounted(() => {
  if (clock) {
    clearInterval(clock)
  }
  stopPolling()
})
</script>

<style scoped>
.pay-hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  border-top: 2px solid var(--brand);
  padding: 18px 16px;
}

.pay-hero-main {
  min-width: 0;
}

.pay-amount {
  margin: 4px 0;
  font-size: 36px;
  font-weight: 800;
  line-height: 1.1;
  color: var(--color-price);
  font-variant-numeric: tabular-nums;
}

.pay-amount small {
  font-size: 18px;
  margin-right: 2px;
}

.pay-meta {
  font-size: var(--font-xs);
  word-break: break-all;
}

.pay-countdown {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  border-radius: var(--radius-md);
  background: var(--surface-muted);
  color: var(--brand);
}

.pay-countdown.expired {
  color: var(--color-muted);
  background: var(--surface-muted);
}

.pay-countdown .app-icon {
  font-size: 22px;
}

.countdown {
  font-size: 24px;
  font-weight: 700;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

.channels {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.channel {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  padding: 14px 12px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-md);
  background: var(--color-surface);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.2s, box-shadow 0.2s, background 0.2s;
}

.channel:hover:not(.disabled) {
  border-color: var(--brand);
}

.channel.active {
  border-color: var(--brand);
  background: var(--brand-soft);
  box-shadow: 0 0 0 2px rgba(225, 37, 27, 0.08);
}

.channel.disabled {
  cursor: not-allowed;
  opacity: 0.6;
  background: var(--surface-subtle);
}

.ch-name {
  font-size: var(--font-md);
  font-weight: 700;
  color: var(--color-text);
}

.ch-desc {
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.ch-tip {
  font-size: var(--font-xs);
  color: var(--color-warning);
}

.ch-check {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--brand);
  color: var(--color-surface);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
}

.actions {
  display: flex;
  gap: 10px;
  margin-top: 14px;
  flex-wrap: wrap;
}

.pay-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 0;
  border-bottom: 1px solid var(--color-border);
}

.pay-item:last-of-type {
  border-bottom: none;
}

.pay-item-img {
  width: 52px;
  height: 52px;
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

.pay-item-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.pay-item-info {
  flex: 1;
  min-width: 0;
}

.pay-item-name {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pay-total {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-top: 10px;
  margin-top: 6px;
  border-top: 1px dashed var(--color-border-strong);
}

.sim-panel {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  padding: 6px 12px;
  background: var(--surface-subtle);
}

.row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 6px 0;
  gap: 10px;
}

.big {
  font-size: 20px;
}

.failed-hint {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 12px;
}

.polling-hint {
  margin-top: 10px;
  font-size: var(--font-xs);
}

.batch-order {
  padding: 10px 0;
  border-top: 1px dashed var(--color-border);
}

.batch-order:first-of-type {
  border-top: 0;
  padding-top: 0;
}

.batch-order-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 4px;
  font-size: var(--font-sm);
}

.batch-order-no {
  color: var(--text-2);
  font-size: var(--font-xs);
}

.batch-order-no:hover {
  color: var(--brand);
}

.batch-order-amt {
  margin-left: auto;
}

.batch-order-meta {
  font-size: var(--font-xs);
}

.batch-pay-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.batch-pay-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface-subtle);
}

.batch-pay-info {
  min-width: 0;
}

.batch-pay-meta {
  margin-top: 3px;
  font-size: var(--font-xs);
  word-break: break-all;
}

.batch-pay-ops {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}

@media (max-width: 767px) {
  .channels {
    grid-template-columns: 1fr;
  }

  .pay-amount {
    font-size: 30px;
  }

  .pay-countdown {
    width: 100%;
    justify-content: space-between;
  }

  .countdown {
    font-size: 20px;
  }

  .batch-pay-row {
    padding: 8px 10px;
  }
}
</style>
