<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button v-if="isPurchaser" type="primary" @click="openCreate">新增供应商</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column prop="contactName" label="联系人" width="110" />
      <el-table-column prop="phone" label="电话" width="130" />
      <el-table-column prop="address" label="地址" min-width="160" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ENABLE' ? 'success' : 'info'">{{ row.status === 'ENABLE' ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="isPurchaser" label="操作" width="100">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row)">编辑</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑供应商' : '新增供应商'" width="440px">
      <el-form label-width="80px">
        <el-form-item label="名称"><el-input v-model="form.name" /></el-form-item>
        <el-form-item label="联系人"><el-input v-model="form.contactName" /></el-form-item>
        <el-form-item label="电话"><el-input v-model="form.phone" /></el-form-item>
        <el-form-item label="地址"><el-input v-model="form.address" /></el-form-item>
        <el-form-item v-if="form.id" label="状态">
          <el-select v-model="form.status" style="width: 100%">
            <el-option label="启用" value="ENABLE" />
            <el-option label="停用" value="DISABLE" />
          </el-select>
        </el-form-item>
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
import { ElMessage } from 'element-plus'
import { ApiError } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface SupplierRow {
  id: number
  name: string
  contactName: string | null
  phone: string | null
  address: string | null
  status: string
}

const auth = useAuthStore()
const isPurchaser = computed(() => auth.staff?.staffRole === 'PURCHASER')
const list = ref<SupplierRow[]>([])
const loading = ref(false)
const dialogVisible = ref(false)
const form = reactive({ id: 0, name: '', contactName: '', phone: '', address: '', status: 'ENABLE' })

async function load() {
  loading.value = true
  try {
    list.value = await http.get<SupplierRow[]>('/erp/suppliers')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, { id: 0, name: '', contactName: '', phone: '', address: '', status: 'ENABLE' })
  dialogVisible.value = true
}

function openEdit(row: SupplierRow) {
  Object.assign(form, { id: row.id, name: row.name, contactName: row.contactName ?? '', phone: row.phone ?? '', address: row.address ?? '', status: row.status })
  dialogVisible.value = true
}

async function save() {
  try {
    if (form.id) {
      await http.put(`/erp/suppliers/${form.id}`, { ...form })
    } else {
      await http.post('/erp/suppliers', { ...form })
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  }
}

onMounted(load)
</script>
