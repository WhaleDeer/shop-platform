<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="query.warehouseId" placeholder="全部仓库" clearable style="width: 150px" @change="search">
        <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
      </el-select>
      <el-input v-model="query.keyword" placeholder="SKU 名称 / 编码" style="width: 180px" clearable @keyup.enter="search" />
      <el-checkbox v-model="query.lowStockOnly" @change="search">仅看预警</el-checkbox>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border :row-class-name="rowClass">
      <el-table-column prop="warehouseName" label="仓库" width="100" />
      <el-table-column prop="skuCode" label="SKU 编码" width="130" />
      <el-table-column prop="skuName" label="SKU 名称" min-width="140" />
      <el-table-column prop="stock" label="在库" width="80" />
      <el-table-column prop="lockedStock" label="锁定" width="80" />
      <el-table-column prop="availableStock" label="可用" width="80" />
      <el-table-column prop="warnStock" label="预警值" width="80" />
      <el-table-column prop="binCode" label="货位" width="90" />
      <el-table-column label="操作" width="260">
        <template #default="{ row }">
          <el-button size="small" @click="openBin(row)">货位</el-button>
          <template v-if="isWarehouse">
            <el-button size="small" @click="openAdjust(row)">调整</el-button>
            <el-button size="small" @click="openWarn(row)">预警值</el-button>
          </template>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="query.page" :page-size="query.pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="binVisible" title="编辑货位" width="360px">
      <el-input v-model="binValue" placeholder="货位编码，如 A-01" />
      <template #footer>
        <el-button @click="binVisible = false">取消</el-button>
        <el-button type="primary" @click="saveBin">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="adjustVisible" title="库存调整" width="400px">
      <el-form label-width="90px">
        <el-form-item label="类型">
          <el-select v-model="adjustForm.type" style="width: 100%">
            <el-option label="其他入库" value="OTHER_IN" />
            <el-option label="其他出库" value="OTHER_OUT" />
          </el-select>
        </el-form-item>
        <el-form-item label="数量"><el-input-number v-model="adjustForm.quantity" :min="1" /></el-form-item>
        <el-form-item label="备注"><el-input v-model="adjustForm.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjustVisible = false">取消</el-button>
        <el-button type="primary" @click="saveAdjust">确认调整</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="warnVisible" title="设置预警库存" width="360px">
      <el-input-number v-model="warnValue" :min="0" />
      <template #footer>
        <el-button @click="warnVisible = false">取消</el-button>
        <el-button type="primary" @click="saveWarn">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface InventoryRow {
  id: number
  warehouseId: number
  warehouseName: string
  skuId: number
  skuCode: string
  skuName: string
  stock: number
  lockedStock: number
  availableStock: number
  warnStock: number
  binCode: string | null
}

interface WarehouseRow {
  id: number
  name: string
}

const auth = useAuthStore()
const isWarehouse = computed(() => auth.staff?.staffRole === 'WAREHOUSE')
const list = ref<InventoryRow[]>([])
const warehouses = ref<WarehouseRow[]>([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ warehouseId: undefined as number | undefined, keyword: '', lowStockOnly: false, page: 1, pageSize: 10 })
const binVisible = ref(false)
const binValue = ref('')
const binTarget = ref<InventoryRow | null>(null)
const adjustVisible = ref(false)
const adjustTarget = ref<InventoryRow | null>(null)
const adjustForm = reactive({ type: 'OTHER_IN', quantity: 1, remark: '' })
const warnVisible = ref(false)
const warnValue = ref(0)
const warnTarget = ref<InventoryRow | null>(null)

function rowClass({ row }: { row: InventoryRow }) {
  return row.warnStock > 0 && row.availableStock <= row.warnStock ? 'low-stock-row' : ''
}

async function load() {
  loading.value = true
  try {
    const params: Record<string, string | number | boolean> = { page: query.page, pageSize: query.pageSize }
    if (query.warehouseId) params.warehouseId = query.warehouseId
    if (query.keyword) params.keyword = query.keyword
    if (query.lowStockOnly) params.lowStockOnly = true
    const data = await http.get<PageResult<InventoryRow>>('/erp/inventory', { params })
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

function openBin(row: InventoryRow) {
  binTarget.value = row
  binValue.value = row.binCode ?? ''
  binVisible.value = true
}

async function saveBin() {
  if (!binTarget.value) return
  try {
    await http.put(`/erp/inventory/${binTarget.value.id}/bin-code`, { binCode: binValue.value })
    ElMessage.success('货位已更新')
    binVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  }
}

function openAdjust(row: InventoryRow) {
  adjustTarget.value = row
  Object.assign(adjustForm, { type: 'OTHER_IN', quantity: 1, remark: '' })
  adjustVisible.value = true
}

async function saveAdjust() {
  if (!adjustTarget.value) return
  try {
    await http.post('/erp/inventory/adjust', {
      warehouseId: adjustTarget.value.warehouseId,
      skuId: adjustTarget.value.skuId,
      ...adjustForm
    })
    ElMessage.success('库存已调整')
    adjustVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '调整失败')
  }
}

function openWarn(row: InventoryRow) {
  warnTarget.value = row
  warnValue.value = row.warnStock
  warnVisible.value = true
}

async function saveWarn() {
  if (!warnTarget.value) return
  try {
    await http.put(`/erp/skus/${warnTarget.value.skuId}/warn-stock`, { warnStock: warnValue.value })
    ElMessage.success('预警值已更新')
    warnVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  }
}

onMounted(async () => {
  try {
    warehouses.value = await http.get<WarehouseRow[]>('/erp/warehouses')
  } catch {
    // 仓库列表失败不影响库存加载
  }
  await load()
})
</script>

<style scoped>
:deep(.low-stock-row) {
  background: #fef2f2;
}
</style>
