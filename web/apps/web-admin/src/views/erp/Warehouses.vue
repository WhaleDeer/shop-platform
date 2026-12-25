<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button v-if="isWarehouse" type="primary" @click="openCreate">新增仓库</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="name" label="名称" width="140" />
      <el-table-column prop="code" label="编码" width="100" />
      <el-table-column prop="address" label="地址" min-width="160" />
      <el-table-column prop="contact" label="联系人" width="100" />
      <el-table-column prop="phone" label="电话" width="130" />
      <el-table-column label="默认仓" width="90">
        <template #default="{ row }">
          <el-tag v-if="row.isDefault" type="success">默认</el-tag>
          <span v-else>-</span>
        </template>
      </el-table-column>
      <el-table-column v-if="isWarehouse" label="操作" width="200">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="!row.isDefault" size="small" type="primary" @click="setDefault(row)">设为默认</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑仓库' : '新增仓库'" width="440px">
      <el-form label-width="80px">
        <el-form-item label="名称"><el-input v-model="form.name" /></el-form-item>
        <el-form-item v-if="!form.id" label="编码"><el-input v-model="form.code" placeholder="如 WH2" /></el-form-item>
        <el-form-item label="地址"><el-input v-model="form.address" /></el-form-item>
        <el-form-item label="联系人"><el-input v-model="form.contact" /></el-form-item>
        <el-form-item label="电话"><el-input v-model="form.phone" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface WarehouseRow {
  id: number
  name: string
  code: string
  address: string | null
  contact: string | null
  phone: string | null
  isDefault: boolean
}

const auth = useAuthStore()
const isWarehouse = computed(() => auth.staff?.staffRole === 'WAREHOUSE')
const list = ref<WarehouseRow[]>([])
const loading = ref(false)
const dialogVisible = ref(false)
const form = reactive({ id: 0, name: '', code: '', address: '', contact: '', phone: '' })

async function load() {
  loading.value = true
  try {
    list.value = await http.get<WarehouseRow[]>('/erp/warehouses')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, { id: 0, name: '', code: '', address: '', contact: '', phone: '' })
  dialogVisible.value = true
}

function openEdit(row: WarehouseRow) {
  Object.assign(form, { id: row.id, name: row.name, code: row.code, address: row.address ?? '', contact: row.contact ?? '', phone: row.phone ?? '' })
  dialogVisible.value = true
}

async function save() {
  try {
    if (form.id) {
      await http.put(`/erp/warehouses/${form.id}`, { ...form })
    } else {
      await http.post('/erp/warehouses', { ...form })
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  }
}

async function setDefault(row: WarehouseRow) {
  try {
    await ElMessageBox.confirm(`确认将「${row.name}」设为默认仓？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/erp/warehouses/${row.id}/set-default`)
    ElMessage.success('已设为默认仓')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
