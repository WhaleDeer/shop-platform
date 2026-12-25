<template>
  <div class="page" v-loading="loading">
    <div class="page-title">收银台</div>
    <template v-if="order">
      <div class="card section">
        <div class="row"><span class="muted">订单号</span><span>{{ order.orderNo }}</span></div>
        <div class="row"><span class="muted">店铺</span><span>{{ order.shopName }}</span></div>
        <div class="row"><span class="muted">应付金额</span><span class="price big">¥{{ order.payAmount }}</span></div>
        <div class="row"><span class="muted">支付剩余时间</span><span class="countdown">{{ countdownText }}</span></div>
      </div>

      <div v-if="!paymentNo" class="card section">
        <div class="section-title">选择支付方式</div>
        <el-radio-group v-model="channel" class="channel-group">
          <el-radio label="BALANCE" border>余额支付（钱包余额 ¥{{ balance }}）</el-radio>
          <el-radio label="SIM_ALIPAY" border>模拟支付宝</el-radio>
          <el-radio label="SIM_WECHAT" border>模拟微信支付</el-radio>
        </el-radio-group>
        <div class="actions">
          <el-button type="primary" :loading="paying" :disabled="expired" @click="pay">立即支付</el-button>
          <el-button @click="router.push(`/orders/${order.orderNo}`)">稍后支付</el-button>
        </div>
      </div>

      <div v-else class="card section sim-cashier">
        <div class="section-title">模拟收银台</div>
        <div class="row"><span class="muted">支付单号</span><span>{{ paymentNo }}</span></div>
        <div class="row"><span class="muted">金额</span><span class="price">¥{{ order.payAmount }}</span></div>
        <div class="row"><span class="muted">状态</span>
          <el-tag :type="paymentStatus === 'SUCCESS' ? 'success' : paymentStatus === 'FAILED' ? 'danger' : 'warning'">
            {{ PAYMENT_STATUS[paymentStatus] ?? paymentStatus }}
          </el-tag>
        </div>
        <div class="actions">
          <el-button type="success" :loading="simBusy" :disabled="paymentStatus !== 'PENDING'" @click="simulate('SUCCESS')">模拟支付成功</el-button>
          <el-button type="danger" :loading="simBusy" :disabled="paymentStatus !== 'PENDING'" @click="simulate('FAIL')">模拟支付失败</el-button>
        </div>
        <div v-if="paymentStatus === 'FAILED'" class="muted">支付失败，可重新选择支付方式发起支付。</div>
        <div v-if="paymentStatus === 'FAILED'" class="actions">
          <el-button type="primary" @click="resetPayment">重新支付</el-button>
        </div>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, PAYMENT_STATUS, type OrderDetail } from '@shop/shared'
import { http } from '@/api/http'

interface PayResult {
  paymentNo: string
  amount?: string
  status: string
  orderStatus: string
  expireAt?: string
}

const route = useRoute()
const router = useRouter()
const order = ref<OrderDetail | null>(null)
const loading = ref(false)
const paying = ref(false)
const simBusy = ref(false)
const channel = ref('SIM_ALIPAY')
const paymentNo = ref('')
const paymentStatus = ref('PENDING')
const balance = ref('0.00')
const now = ref(Date.now())
let clock: ReturnType<typeof setInterval> | null = null
let pollTimer: ReturnType<typeof setInterval> | null = null

const expireAt = computed(() => {
  if (!order.value) {
    return 0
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

async function load() {
  loading.value = true
  try {
    const o = await http.get<OrderDetail>(`/orders/${route.params.orderNo}`)
    order.value = o
    if (o.status !== 'PENDING_PAY') {
      ElMessage.info('订单当前无需支付')
      await router.replace(`/orders/${o.orderNo}`)
      return
    }
    try {
      const wallet = await http.get<{ balance: string }>('/user/wallet')
      balance.value = wallet.balance
    } catch {
      // 钱包余额加载失败不阻塞收银台
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function pay() {
  if (!order.value) {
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

async function simulate(result: 'SUCCESS' | 'FAIL') {
  if (!paymentNo.value) {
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
  if (pollTimer) {
    clearInterval(pollTimer)
  }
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
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 12px;
}

.section {
  margin-bottom: 12px;
}

.section-title {
  font-weight: 600;
  margin-bottom: 10px;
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

.countdown {
  font-variant-numeric: tabular-nums;
  color: var(--color-warning);
}

.channel-group {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
}

.actions {
  display: flex;
  gap: 10px;
  margin-top: 12px;
  flex-wrap: wrap;
}
</style>
