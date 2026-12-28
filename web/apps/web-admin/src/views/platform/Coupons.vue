<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新建平台券</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="name" label="名称" min-width="150" />
      <el-table-column label="类型" width="100">
        <template #default="{ row }">{{ COUPON_TYPE[row.type] ?? row.type }}</template>
      </el-table-column>
      <el-table-column label="门槛" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.thresholdAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="优惠" width="130">
        <template #default="{ row }">
          <span v-if="row.type === 'FIXED'">减 {{ formatMoney(row.discountAmount) }}</span>
          <span v-else>打 {{ Number(row.discountRate) * 10 }} 折</span>
        </template>
      </el-table-column>
      <el-table-column label="发行/领取/使用" width="150">
        <template #default="{ row }">{{ row.totalCount }} / {{ row.issuedCount }} / {{ row.usedCount }}</template>
      </el-table-column>
      <el-table-column label="每人限领" width="90">
        <template #default>1 张</template>
      </el-table-column>
      <el-table-column label="有效期" width="230">
        <template #default="{ row }">{{ formatTime(row.startTime) }} ~ {{ formatTime(row.endTime) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="couponStatus(row).type">{{ couponStatus(row).label }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button v-if="canStop(row)" size="small" type="danger" @click="stop(row)">停止</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="dialogVisible" title="新建平台券" width="480px">
      <el-form :model="form" label-width="100px">
        <el-form-item label="名称"><el-input v-model="form.name" /></el-form-item>
        <el-form-item label="类型">
          <el-select v-model="form.type" style="width: 100%">
            <el-option label="满减券" value="FIXED" />
            <el-option label="折扣券" value="DISCOUNT" />
          </el-select>
        </el-form-item>
        <el-form-item label="门槛金额"><el-input v-model="form.thresholdAmount" /></el-form-item>
        <el-form-item v-if="form.type === 'FIXED'" label="面额"><el-input v-model="form.discountAmount" /></el-form-item>
        <template v-else>
          <el-form-item label="折扣率"><el-input v-model="form.discountRate" placeholder="0.90 表示 9 折" /></el-form-item>
          <el-form-item label="最高优惠"><el-input v-model="form.maxDiscountAmount" placeholder="留空不封顶" /></el-form-item>
        </template>
        <el-form-item label="发行数量"><el-input-number v-model="form.totalCount" :min="1" /></el-form-item>
        <el-form-item label="限领规则"><span style="color: var(--color-muted)">每人限领 1 张</span></el-form-item>
        <el-form-item label="开始时间"><el-date-picker v-model="form.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss+08:00" style="width: 100%" /></el-form-item>
        <el-form-item label="结束时间"><el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss+08:00" style="width: 100%" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="create">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, COUPON_TYPE, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface CouponRow {
  id: number
  name: string
  type: string
  thresholdAmount: string
  discountAmount: string | null
  discountRate: string | null
  maxDiscountAmount: string | null
  totalCount: number
  issuedCount: number
  usedCount: number
  startTime: string
  endTime: string
  status: string
}

const list = ref<CouponRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const form = reactive({
  name: '', type: 'FIXED', thresholdAmount: '0', discountAmount: '', discountRate: '',
  maxDiscountAmount: '', totalCount: 100, startTime: '', endTime: ''
})

function couponStatus(row: { status: string; startTime: string; endTime: string }) {
  if (row.status !== 'ACTIVE') {
    return { label: '已停止', type: 'info' as const }
  }
  const now = Date.now()
  if (new Date(row.startTime).getTime() > now) {
    return { label: '未开始', type: 'warning' as const }
  }
  if (new Date(row.endTime).getTime() <= now) {
    return { label: '已结束', type: 'info' as const }
  }
  return { label: '发放中', type: 'success' as const }
}

function canStop(row: { status: string; endTime: string }) {
  return row.status === 'ACTIVE' && new Date(row.endTime).getTime() > Date.now()
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<CouponRow>>('/admin/coupons', { params: { page: page.value, pageSize } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, {
    name: '', type: 'FIXED', thresholdAmount: '0', discountAmount: '', discountRate: '',
    maxDiscountAmount: '', totalCount: 100, startTime: '', endTime: ''
  })
  dialogVisible.value = true
}

async function create() {
  saving.value = true
  try {
    await http.post('/admin/coupons', {
      name: form.name,
      type: form.type,
      thresholdAmount: form.thresholdAmount,
      discountAmount: form.type === 'FIXED' ? form.discountAmount : null,
      discountRate: form.type === 'DISCOUNT' ? form.discountRate : null,
      maxDiscountAmount: form.type === 'DISCOUNT' && form.maxDiscountAmount ? form.maxDiscountAmount : null,
      totalCount: form.totalCount,
      startTime: form.startTime,
      endTime: form.endTime
    })
    ElMessage.success('已创建')
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '创建失败')
  } finally {
    saving.value = false
  }
}

async function stop(row: CouponRow) {
  try {
    await ElMessageBox.confirm(`确认停止「${row.name}」？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/admin/coupons/${row.id}/stop`)
    ElMessage.success('已停止')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
