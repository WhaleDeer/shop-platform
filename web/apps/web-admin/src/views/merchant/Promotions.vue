<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新建满减活动</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column label="门槛" width="110">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.thresholdAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="减额" width="110">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.reduceAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="有效期" width="260">
        <template #default="{ row }">{{ formatTime(row.startTime) }} ~ {{ formatTime(row.endTime) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'">{{ row.status === 'ACTIVE' ? '进行中' : '已停止' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button v-if="row.status === 'ACTIVE'" size="small" type="danger" @click="stop(row)">停止</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" title="新建满减活动" width="460px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="名称"><el-input v-model="form.name" /></el-form-item>
        <el-form-item label="门槛金额"><el-input v-model="form.thresholdAmount" /></el-form-item>
        <el-form-item label="减免金额"><el-input v-model="form.reduceAmount" /></el-form-item>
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
import { ApiError, formatMoney, formatTime } from '@shop/shared'
import { http } from '@/api/http'

interface PromotionRow {
  id: number
  name: string
  thresholdAmount: string
  reduceAmount: string
  startTime: string
  endTime: string
  status: string
}

const list = ref<PromotionRow[]>([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const form = reactive({ name: '', thresholdAmount: '', reduceAmount: '', startTime: '', endTime: '' })

async function load() {
  loading.value = true
  try {
    list.value = await http.get<PromotionRow[]>('/merchant/promotions')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, { name: '', thresholdAmount: '', reduceAmount: '', startTime: '', endTime: '' })
  dialogVisible.value = true
}

async function create() {
  saving.value = true
  try {
    await http.post('/merchant/promotions', { ...form })
    ElMessage.success('已创建')
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '创建失败')
  } finally {
    saving.value = false
  }
}

async function stop(row: PromotionRow) {
  try {
    await ElMessageBox.confirm(`确认停止「${row.name}」？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/merchant/promotions/${row.id}/stop`)
    ElMessage.success('已停止')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
