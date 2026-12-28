<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="店铺名 / 店主账号" style="width: 220px" clearable @keyup.enter="search" />
      <el-select v-model="query.status" placeholder="状态" clearable style="width: 140px">
        <el-option v-for="(label, key) in MERCHANT_STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="shopName" label="店铺名称" min-width="150" />
      <el-table-column prop="ownerLoginName" label="店主账号" />
      <el-table-column prop="contactName" label="联系人" />
      <el-table-column prop="contactPhone" label="联系电话" />
      <el-table-column label="佣金率" width="100">
        <template #default="{ row }">{{ row.commissionRate }}</template>
      </el-table-column>
      <el-table-column label="营业" width="90">
        <template #default="{ row }">{{ row.openStatus === 'OPEN' ? '营业中' : '打烊' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'APPROVED' ? 'success' : row.status === 'PENDING' ? 'warning' : row.status === 'FROZEN' ? 'danger' : 'info'">
            {{ MERCHANT_STATUS[row.status] ?? row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="330">
        <template #default="{ row }">
          <el-button size="small" @click="showDetail(row)">详情</el-button>
          <template v-if="row.status === 'PENDING'">
            <el-button size="small" type="success" @click="approve(row)">通过</el-button>
            <el-button size="small" type="danger" @click="reject(row)">拒绝</el-button>
          </template>
          <el-button size="small" @click="openCommission(row)">改佣金</el-button>
          <el-button v-if="row.status === 'APPROVED'" size="small" type="danger" @click="freeze(row, true)">冻结</el-button>
          <el-button v-if="row.status === 'FROZEN'" size="small" type="success" @click="freeze(row, false)">解冻</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="query.page" :page-size="query.pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="detailVisible" title="商家详情" width="560px">
      <el-descriptions v-if="detail" :column="1" border>
        <el-descriptions-item label="店铺名称">{{ detail.shopName }}</el-descriptions-item>
        <el-descriptions-item label="店主账号">{{ detail.ownerLoginName }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ MERCHANT_STATUS[detail.status] ?? detail.status }}</el-descriptions-item>
        <el-descriptions-item label="拒绝原因">{{ detail.rejectReason ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="佣金率">{{ detail.commissionRate }}</el-descriptions-item>
        <el-descriptions-item label="简介">{{ detail.description ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="员工列表">
          <div v-for="s in detail.staff ?? []" :key="s.id">{{ s.loginName }}（{{ DEPT[s.dept] }} / {{ STAFF_ROLE[s.staffRole] }} / {{ s.status }}）</div>
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <el-dialog v-model="commissionVisible" title="调整佣金率" width="380px">
      <el-form label-width="90px">
        <el-form-item label="佣金率">
          <el-input v-model="commissionValue" placeholder="0.05 表示 5%" />
          <div style="font-size: 12px; color: var(--color-muted)">取值 0 ~ 0.9999（须小于 1），0.05 表示 5%</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="commissionVisible = false">取消</el-button>
        <el-button type="primary" @click="saveCommission">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, DEPT, MERCHANT_STATUS, STAFF_ROLE, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface MerchantRow {
  id: number
  shopName: string
  ownerLoginName: string
  contactName: string
  contactPhone: string
  status: string
  rejectReason: string | null
  commissionRate: string
  openStatus: string
  description: string | null
  staff?: { id: number; loginName: string; dept: string; staffRole: string; status: string }[]
}

const list = ref<MerchantRow[]>([])
const total = ref(0)
const loading = ref(false)
const detailVisible = ref(false)
const detail = ref<MerchantRow | null>(null)
const commissionVisible = ref(false)
const commissionValue = ref('')
const commissionTarget = ref<MerchantRow | null>(null)
const query = reactive({ keyword: '', status: '', page: 1, pageSize: 10 })

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<MerchantRow>>('/admin/merchants', { params: { ...query } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

async function showDetail(row: MerchantRow) {
  try {
    detail.value = await http.get<MerchantRow>(`/admin/merchants/${row.id}`)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

async function approve(row: MerchantRow) {
  try {
    await http.post(`/admin/merchants/${row.id}/review`, { approve: true })
    ElMessage.success('已通过审核')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function reject(row: MerchantRow) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('请输入拒绝原因', '拒绝入驻', { inputPattern: /\S+/, inputErrorMessage: '原因不能为空' })
    reason = result.value
  } catch {
    return
  }
  try {
    await http.post(`/admin/merchants/${row.id}/review`, { approve: false, rejectReason: reason })
    ElMessage.success('已拒绝')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

function openCommission(row: MerchantRow) {
  commissionTarget.value = row
  commissionValue.value = row.commissionRate
  commissionVisible.value = true
}

async function saveCommission() {
  if (!commissionTarget.value) {
    return
  }
  const rate = Number(commissionValue.value)
  if (!commissionValue.value || Number.isNaN(rate) || rate < 0 || rate >= 1) {
    ElMessage.warning('佣金率须为 0 ~ 0.9999 之间的小数（如 0.05 表示 5%）')
    return
  }
  try {
    await http.post(`/admin/merchants/${commissionTarget.value.id}/commission`, { commissionRate: commissionValue.value })
    ElMessage.success('佣金率已更新')
    commissionVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  }
}

async function freeze(row: MerchantRow, freezeAction: boolean) {
  try {
    await ElMessageBox.confirm(
      `确认${freezeAction ? '冻结' : '解冻'}商家「${row.shopName}」？`,
      '提示',
      { type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await http.post(`/admin/merchants/${row.id}/${freezeAction ? 'freeze' : 'unfreeze'}`)
    ElMessage.success(freezeAction ? '已冻结' : '已解冻')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
