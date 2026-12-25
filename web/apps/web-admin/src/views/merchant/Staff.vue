<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新建员工</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="loginName" label="登录名" />
      <el-table-column prop="nickname" label="昵称" />
      <el-table-column label="部门">
        <template #default="{ row }">{{ DEPT[row.dept] ?? row.dept }}</template>
      </el-table-column>
      <el-table-column label="角色">
        <template #default="{ row }">{{ STAFF_ROLE[row.staffRole] ?? row.staffRole }}</template>
      </el-table-column>
      <el-table-column label="状态">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ACTIVE' ? 'success' : 'info'">{{ row.status === 'ACTIVE' ? '启用' : '禁用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="260">
        <template #default="{ row }">
          <el-button v-if="row.staffRole !== 'OWNER'" size="small" @click="toggleStatus(row)">
            {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
          </el-button>
          <el-button size="small" @click="openReset(row)">重置密码</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="createVisible" title="新建员工" width="460px">
      <el-form :model="createForm" label-width="90px">
        <el-form-item label="登录名">
          <el-input v-model="createForm.loginName" />
        </el-form-item>
        <el-form-item label="昵称">
          <el-input v-model="createForm.nickname" />
        </el-form-item>
        <el-form-item label="初始密码">
          <el-input v-model="createForm.password" placeholder="至少 8 位，含字母和数字" />
        </el-form-item>
        <el-form-item label="部门">
          <el-select v-model="createForm.dept" @change="onDeptChange" style="width: 100%">
            <el-option label="商家运营" value="MERCHANT" />
            <el-option label="ERP 仓储" value="ERP" />
          </el-select>
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="createForm.staffRole" style="width: 100%">
            <el-option v-for="r in roleOptions" :key="r.value" :label="r.label" :value="r.value" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="create">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resetVisible" title="重置密码" width="400px">
      <el-form label-width="90px">
        <el-form-item label="新密码">
          <el-input v-model="resetPassword" placeholder="至少 8 位，含字母和数字" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resetVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="reset">确认重置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, DEPT, STAFF_ROLE } from '@shop/shared'
import { http } from '@/api/http'

interface StaffRow {
  id: number
  accountId: number
  loginName: string
  nickname: string
  dept: 'MERCHANT' | 'ERP'
  staffRole: string
  status: string
}

const list = ref<StaffRow[]>([])
const loading = ref(false)
const saving = ref(false)
const createVisible = ref(false)
const resetVisible = ref(false)
const resetPassword = ref('')
const resetTarget = ref<StaffRow | null>(null)
const createForm = reactive({ loginName: '', nickname: '', password: '', dept: 'ERP', staffRole: 'WAREHOUSE' })

const roleOptions = computed(() => {
  if (createForm.dept === 'MERCHANT') {
    return [{ label: '运营', value: 'OPERATOR' }]
  }
  return [
    { label: '仓管', value: 'WAREHOUSE' },
    { label: '采购', value: 'PURCHASER' },
    { label: '财务', value: 'FINANCE' }
  ]
})

async function load() {
  loading.value = true
  try {
    list.value = await http.get<StaffRow[]>('/merchant/staff')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function onDeptChange() {
  createForm.staffRole = roleOptions.value[0].value
}

function openCreate() {
  Object.assign(createForm, { loginName: '', nickname: '', password: '', dept: 'ERP', staffRole: 'WAREHOUSE' })
  createVisible.value = true
}

async function create() {
  saving.value = true
  try {
    await http.post('/merchant/staff', { ...createForm })
    ElMessage.success('员工已创建')
    createVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '创建失败')
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row: StaffRow) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await ElMessageBox.confirm(`确认${next === 'DISABLED' ? '禁用' : '启用'}员工 ${row.loginName}？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.put(`/merchant/staff/${row.id}`, { status: next })
    ElMessage.success('已更新')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

function openReset(row: StaffRow) {
  resetTarget.value = row
  resetPassword.value = ''
  resetVisible.value = true
}

async function reset() {
  if (!resetTarget.value) {
    return
  }
  saving.value = true
  try {
    await http.put(`/merchant/staff/${resetTarget.value.id}/password`, { newPassword: resetPassword.value })
    ElMessage.success('密码已重置')
    resetVisible.value = false
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '重置失败')
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>
