<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button v-if="isWarehouse" type="primary" @click="openCreate">新增仓库</el-button>
      <el-button v-if="isWarehouse" @click="openTransfer">库存调拨</el-button>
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
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 'DISABLE' ? 'info' : 'success'">{{ row.status === 'DISABLE' ? '已停用' : '启用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="isWarehouse" label="操作" width="280">
        <template #default="{ row }">
          <el-button size="small" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="!row.isDefault" size="small" type="primary" @click="setDefault(row)">设为默认</el-button>
          <el-button v-if="row.status !== 'DISABLE'" size="small" type="warning" @click="toggleStatus(row)">停用</el-button>
          <el-button v-else size="small" type="success" @click="toggleStatus(row)">启用</el-button>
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

    <el-dialog v-model="transferVisible" title="库存调拨" width="480px">
      <el-form label-width="90px">
        <el-form-item label="源仓库">
          <el-select v-model="transferForm.fromWarehouseId" style="width: 100%">
            <el-option v-for="w in enabledWarehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="目标仓库">
          <el-select v-model="transferForm.toWarehouseId" style="width: 100%">
            <el-option v-for="w in enabledWarehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="SKU">
          <el-select v-model="transferForm.skuId" filterable placeholder="选择要调拨的商品规格" style="width: 100%">
            <el-option v-for="s in skuOptions" :key="s.skuId" :label="`${s.spuName} / ${s.skuName}（${s.skuCode}）`" :value="s.skuId" />
          </el-select>
        </el-form-item>
        <el-form-item label="数量"><el-input-number v-model="transferForm.quantity" :min="1" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="transferForm.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferVisible = false">取消</el-button>
        <el-button type="primary" :loading="transferring" :disabled="transferring" @click="submitTransfer">确认调拨</el-button>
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
  status: string
}

const auth = useAuthStore()
const isWarehouse = computed(() => auth.staff?.staffRole === 'WAREHOUSE')
const list = ref<WarehouseRow[]>([])
const loading = ref(false)
const dialogVisible = ref(false)
const form = reactive({ id: 0, name: '', code: '', address: '', contact: '', phone: '', status: 'ENABLE' })
const transferVisible = ref(false)
const transferring = ref(false)
const skuOptions = ref<{ skuId: number; skuCode: string; skuName: string; spuName: string }[]>([])
const transferForm = reactive({
  fromWarehouseId: undefined as number | undefined,
  toWarehouseId: undefined as number | undefined,
  skuId: undefined as number | undefined,
  quantity: 1,
  remark: ''
})
const enabledWarehouses = computed(() => list.value.filter((w) => w.status !== 'DISABLE'))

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
  Object.assign(form, { id: 0, name: '', code: '', address: '', contact: '', phone: '', status: 'ENABLE' })
  dialogVisible.value = true
}

function openEdit(row: WarehouseRow) {
  Object.assign(form, {
    id: row.id, name: row.name, code: row.code, address: row.address ?? '', contact: row.contact ?? '',
    phone: row.phone ?? '', status: row.status ?? 'ENABLE'
  })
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

async function toggleStatus(row: WarehouseRow) {
  const next = row.status === 'DISABLE' ? 'ENABLE' : 'DISABLE'
  if (next === 'DISABLE') {
    try {
      await ElMessageBox.confirm(`确认停用仓库「${row.name}」？停用后不可用于采购入库或设为默认仓`, '提示', { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    await http.put(`/erp/warehouses/${row.id}`, {
      name: row.name, code: row.code, address: row.address, contact: row.contact, phone: row.phone, status: next
    })
    ElMessage.success(next === 'DISABLE' ? '已停用' : '已启用')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function openTransfer() {
  try {
    skuOptions.value = await http.get<{ skuId: number; skuCode: string; skuName: string; spuName: string }[]>('/erp/skus')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载 SKU 失败')
    return
  }
  Object.assign(transferForm, { fromWarehouseId: undefined, toWarehouseId: undefined, skuId: undefined, quantity: 1, remark: '' })
  transferVisible.value = true
}

async function submitTransfer() {
  if (transferring.value) {
    return
  }
  if (!transferForm.fromWarehouseId || !transferForm.toWarehouseId) {
    ElMessage.warning('请选择源仓库和目标仓库')
    return
  }
  if (transferForm.fromWarehouseId === transferForm.toWarehouseId) {
    ElMessage.warning('源仓库和目标仓库不能相同')
    return
  }
  if (!transferForm.skuId) {
    ElMessage.warning('请选择要调拨的 SKU')
    return
  }
  transferring.value = true
  try {
    await http.post('/erp/inventory/transfer', {
      fromWarehouseId: transferForm.fromWarehouseId,
      toWarehouseId: transferForm.toWarehouseId,
      skuId: transferForm.skuId,
      quantity: transferForm.quantity,
      remark: transferForm.remark || undefined
    })
    ElMessage.success('调拨成功')
    transferVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '调拨失败')
  } finally {
    transferring.value = false
  }
}

onMounted(load)
</script>
