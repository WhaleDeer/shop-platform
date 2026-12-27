<template>
  <div class="page" v-loading="loading">
    <div class="page-title">我的钱包</div>

    <div class="card section balance-card">
      <div class="muted">可用余额</div>
      <div class="balance price">¥{{ wallet.balance }}</div>
      <div class="muted">冻结金额 ¥{{ wallet.frozen }}</div>
    </div>

    <div class="card section">
      <div class="section-title">余额充值</div>
      <div class="recharge-form">
        <el-input v-model="amount" placeholder="充值金额（0.01 - 50000）" />
        <el-select v-model="channel" style="width: 160px">
          <el-option label="模拟支付宝" value="SIM_ALIPAY" />
          <el-option label="模拟微信" value="SIM_WECHAT" />
        </el-select>
        <el-button type="primary" :loading="creating" @click="createRecharge">创建充值单</el-button>
      </div>

      <div v-if="rechargeNo" class="sim-box">
        <div class="row"><span class="muted">充值单号</span><span>{{ rechargeNo }}</span></div>
        <div class="row"><span class="muted">金额</span><span class="price">¥{{ rechargeAmount }}</span></div>
        <div class="row"><span class="muted">状态</span>
          <el-tag :type="rechargeStatus === 'SUCCESS' ? 'success' : rechargeStatus === 'FAILED' ? 'danger' : 'warning'">
            {{ PAYMENT_STATUS[rechargeStatus] ?? rechargeStatus }}
          </el-tag>
        </div>
        <div class="actions">
          <el-button type="success" :disabled="rechargeStatus !== 'PENDING'" :loading="simBusy" @click="simulate('SUCCESS')">模拟支付成功</el-button>
          <el-button type="danger" :disabled="rechargeStatus !== 'PENDING'" :loading="simBusy" @click="simulate('FAIL')">模拟支付失败</el-button>
          <el-button v-if="rechargeStatus === 'FAILED'" @click="resetRecharge">重新充值</el-button>
        </div>
      </div>
    </div>

    <div class="card section">
      <div class="section-title">钱包流水</div>
      <div v-for="t in transactions" :key="t.id" class="txn-row">
        <div>
          <div>{{ WALLET_TXN_TYPE[t.type] ?? t.type }}</div>
          <div class="muted small">{{ formatTime(t.createdAt) }} {{ t.remark ? `· ${t.remark}` : '' }}</div>
        </div>
        <div class="txn-amount">
          <div :class="Number(t.amount) >= 0 ? 'in' : 'out'">{{ Number(t.amount) >= 0 ? '+' : '' }}{{ t.amount }}</div>
          <div class="muted small">余额 {{ t.balanceAfter }}</div>
        </div>
      </div>
      <el-empty v-if="!transactions.length" description="暂无流水" :image-size="60" />
      <div class="pager">
        <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="prev, pager, next" background small @current-change="loadTransactions" />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, PAYMENT_STATUS, WALLET_TXN_TYPE, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface WalletTxn {
  id: number
  type: string
  amount: string
  balanceAfter: string
  remark: string | null
  createdAt: string
}

interface RechargeRow {
  rechargeNo: string
  amount: string
  status: string
}

const loading = ref(false)
const creating = ref(false)
const simBusy = ref(false)
const wallet = reactive({ balance: '0.00', frozen: '0.00' })
const transactions = ref<WalletTxn[]>([])
const page = ref(1)
const total = ref(0)
const amount = ref('')
const channel = ref('SIM_ALIPAY')
const rechargeNo = ref('')
const rechargeAmount = ref('')
const rechargeStatus = ref('PENDING')
let pollTimer: ReturnType<typeof setInterval> | null = null

async function loadWallet() {
  const data = await http.get<{ balance: string; frozen: string }>('/user/wallet')
  wallet.balance = data.balance
  wallet.frozen = data.frozen
}

async function loadTransactions() {
  const data = await http.get<PageResult<WalletTxn>>('/user/wallet/transactions', { params: { page: page.value, pageSize: 10 } })
  transactions.value = data.list
  total.value = data.total
}

async function createRecharge() {
  const value = amount.value.trim()
  if (!/^\d+(\.\d{1,2})?$/.test(value) || Number(value) < 0.01 || Number(value) > 50000) {
    ElMessage.warning('请输入 0.01 - 50000 之间的金额，最多两位小数')
    return
  }
  if (creating.value) {
    return
  }
  stopPolling()
  creating.value = true
  try {
    const data = await http.post<RechargeRow>('/user/wallet/recharges', { amount: value, channel: channel.value })
    rechargeNo.value = data.rechargeNo
    rechargeAmount.value = data.amount
    rechargeStatus.value = 'PENDING'
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '创建充值单失败')
  } finally {
    creating.value = false
  }
}

async function simulate(result: 'SUCCESS' | 'FAIL') {
  if (!rechargeNo.value || simBusy.value) {
    return
  }
  simBusy.value = true
  try {
    await http.post('/pay/sim/trades', { bizType: 'RECHARGE', bizNo: rechargeNo.value, result })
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
  pollRecharge()
  pollTimer = setInterval(pollRecharge, 1500)
}

async function pollRecharge() {
  if (!rechargeNo.value) {
    return
  }
  try {
    const data = await http.get<RechargeRow>(`/user/wallet/recharges/${rechargeNo.value}`)
    rechargeStatus.value = data.status
    if (data.status === 'SUCCESS') {
      stopPolling()
      ElMessage.success('充值成功')
      await Promise.all([loadWallet(), loadTransactions()])
    } else if (data.status === 'FAILED' || data.status === 'CLOSED') {
      stopPolling()
    }
  } catch {
    // 轮询失败忽略
  }
}

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function resetRecharge() {
  stopPolling()
  rechargeNo.value = ''
  rechargeStatus.value = 'PENDING'
}

onMounted(async () => {
  loading.value = true
  try {
    await Promise.all([loadWallet(), loadTransactions()])
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
})

onUnmounted(() => {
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

.balance-card {
  padding: 18px;
  border: 0;
  background: linear-gradient(135deg, var(--brand), var(--brand-dark));
  color: var(--surface);
}

.balance-card .muted {
  color: rgba(255, 255, 255, 0.8);
  font-size: var(--font-xs);
}

.balance {
  font-size: 32px;
  font-weight: 800;
  color: var(--surface);
  margin: 4px 0;
}

.recharge-form {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.recharge-form :deep(.el-input) {
  width: 220px;
}

@media (max-width: 767px) {
  .recharge-form :deep(.el-input),
  .recharge-form :deep(.el-select) {
    width: 100% !important;
  }

  .recharge-form :deep(.el-button) {
    width: 100%;
  }
}

.sim-box {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border);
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
  margin-top: 10px;
  flex-wrap: wrap;
}

.txn-row {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 0;
  border-top: 1px solid var(--color-border);
}

.txn-row:first-of-type {
  border-top: none;
}

.small {
  font-size: 12px;
}

.txn-amount {
  text-align: right;
  white-space: nowrap;
}

.in {
  color: var(--color-success);
  font-weight: 600;
}

.out {
  color: var(--color-error);
  font-weight: 600;
}

.pager {
  display: flex;
  justify-content: center;
  margin-top: 10px;
}
</style>
