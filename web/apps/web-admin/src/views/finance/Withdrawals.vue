<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openApply">申请提现</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="withdrawNo" label="提现单号" width="200" />
      <el-table-column label="金额" width="110">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.amount) }}</span></template>
      </el-table-column>
      <el-table-column prop="bankName" label="银行" width="120" />
      <el-table-column prop="accountName" label="户名" width="110" />
      <el-table-column prop="accountNo" label="账号" width="180" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'PAID' ? 'success' : row.status === 'REJECTED' ? 'danger' : 'warning'">{{ WITHDRAWAL_STATUS[row.status] ?? row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="rejectReason" label="拒绝原因" min-width="120" />
      <el-table-column label="申请时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="10" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="applyVisible" title="申请提现" width="440px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="提现金额"><el-input v-model="form.amount" placeholder="最低 1.00 元" /></el-form-item>
        <el-form-item label="银行名称"><el-input v-model="form.bankName" /></el-form-item>
        <el-form-item label="账户名"><el-input v-model="form.accountName" /></el-form-item>
        <el-form-item label="银行账号"><el-input v-model="form.accountNo" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="applyVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" :disabled="submitting" @click="submit">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, WITHDRAWAL_STATUS, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface WithdrawalRow {
  id: number
  withdrawNo: string
  amount: string
  bankName: string
  accountName: string
  accountNo: string
  status: string
  rejectReason: string | null
  createdAt: string
}

const list = ref<WithdrawalRow[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(false)
const applyVisible = ref(false)
const submitting = ref(false)
const form = reactive({ amount: '', bankName: '', accountName: '', accountNo: '' })

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<WithdrawalRow>>('/finance/withdrawals', { params: { page: page.value, pageSize: 10 } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openApply() {
  Object.assign(form, { amount: '', bankName: '', accountName: '', accountNo: '' })
  applyVisible.value = true
}

async function submit() {
  if (submitting.value) {
    return
  }
  const amount = form.amount.trim()
  if (!/^\d+(\.\d{1,2})?$/.test(amount) || Number(amount) < 1) {
    ElMessage.warning('请输入不低于 1.00 元且最多两位小数的提现金额')
    return
  }
  const bankName = form.bankName.trim()
  const accountName = form.accountName.trim()
  const accountNo = form.accountNo.trim()
  if (!bankName || !accountName || !accountNo) {
    ElMessage.warning('请填写完整的银行名称、账户名和银行账号')
    return
  }
  if (!/^\d{6,32}$/.test(accountNo)) {
    ElMessage.warning('银行账号应为 6-32 位数字')
    return
  }
  submitting.value = true
  try {
    await http.post('/finance/withdrawals', { amount, bankName, accountName, accountNo })
    ElMessage.success('提现申请已提交')
    applyVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '提交失败')
  } finally {
    submitting.value = false
  }
}

onMounted(load)
</script>
