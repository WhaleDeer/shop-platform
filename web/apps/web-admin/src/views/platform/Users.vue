<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="登录名 / 昵称 / 手机号" style="width: 220px" clearable @keyup.enter="search" />
      <el-select v-model="query.status" placeholder="状态" clearable style="width: 130px">
        <el-option label="正常" value="ACTIVE" />
        <el-option label="已禁用" value="DISABLED" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="loginName" label="登录名" />
      <el-table-column prop="nickname" label="昵称" />
      <el-table-column prop="phone" label="手机号" />
      <el-table-column prop="shopName" label="关联店铺" />
      <el-table-column label="管理员">
        <template #default="{ row }">{{ row.adminLevel ?? '-' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'danger'">{{ row.status === 'ACTIVE' ? '正常' : '已禁用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="注册时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="170">
        <template #default="{ row }">
          <el-button size="small" @click="showDetail(row)">详情</el-button>
          <el-button size="small" :type="row.status === 'ACTIVE' ? 'danger' : 'success'" @click="toggleStatus(row)">
            {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="query.page" :page-size="query.pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="detailVisible" title="用户详情" width="480px">
      <el-descriptions v-if="detail" :column="1" border>
        <el-descriptions-item label="登录名">{{ detail.loginName }}</el-descriptions-item>
        <el-descriptions-item label="昵称">{{ detail.nickname }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ detail.phone ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="管理员">{{ detail.adminLevel ?? '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ detail.status }}</el-descriptions-item>
        <el-descriptions-item label="钱包余额">{{ detail.wallet ? formatMoney(detail.wallet.balance) : '-' }}</el-descriptions-item>
        <el-descriptions-item label="员工身份">
          {{ detail.staff ? `${detail.staff.shopName} / ${DEPT[detail.staff.dept] ?? detail.staff.dept} / ${STAFF_ROLE[detail.staff.staffRole] ?? detail.staff.staffRole}` : '无' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, DEPT, STAFF_ROLE, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface UserRow {
  id: number
  loginName: string
  phone: string | null
  nickname: string
  adminLevel: string | null
  status: string
  shopName: string | null
  createdAt: string
}

interface UserDetail extends UserRow {
  wallet: { balance: string } | null
  staff: { shopName: string; dept: string; staffRole: string; status: string } | null
}

const list = ref<UserRow[]>([])
const total = ref(0)
const loading = ref(false)
const detailVisible = ref(false)
const detail = ref<UserDetail | null>(null)
const query = reactive({ keyword: '', status: '', page: 1, pageSize: 10 })

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<UserRow>>('/admin/users', { params: { ...query } })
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

async function showDetail(row: UserRow) {
  try {
    detail.value = await http.get<UserDetail>(`/admin/users/${row.id}`)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

async function toggleStatus(row: UserRow) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await ElMessageBox.confirm(`确认${next === 'DISABLED' ? '禁用' : '启用'}账号 ${row.loginName}？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/admin/users/${row.id}/status`, { status: next })
    ElMessage.success('已更新')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
