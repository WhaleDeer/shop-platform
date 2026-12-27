<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button v-if="isWarehouse" type="primary" @click="openCreate">新建盘点</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="stocktakeNo" label="盘点单号" width="210" />
      <el-table-column prop="warehouseName" label="仓库" width="100" />
      <el-table-column prop="itemCount" label="SKU 数" width="80" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'COMPLETED' ? 'success' : row.status === 'CANCELLED' ? 'info' : 'warning'">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="120" />
      <el-table-column label="创建时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button size="small" @click="openDetail(row)">查看</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="createVisible" title="新建盘点" width="480px">
      <el-form label-width="90px">
        <el-form-item label="仓库">
          <el-select v-model="createForm.warehouseId" style="width: 100%" @change="loadInventoryOptions">
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="盘点 SKU">
          <el-select v-model="createForm.skuIds" multiple filterable placeholder="选择要盘点的 SKU" style="width: 100%">
            <el-option v-for="s in skuOptions" :key="s.skuId" :label="`${s.skuName}（${s.skuCode}）库存 ${s.stock}`" :value="s.skuId" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="createForm.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" @click="create">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="盘点详情" width="680px">
      <template v-if="detail">
        <div class="toolbar">
          <span>单号：{{ detail.stocktakeNo }}</span>
          <el-tag>{{ statusLabel(detail.status) }}</el-tag>
          <template v-if="detail.status === 'DRAFT' && isWarehouse">
            <el-button size="small" type="primary" @click="saveActual">保存实盘</el-button>
            <el-button size="small" type="success" @click="complete">完成盘点</el-button>
            <el-button size="small" type="danger" @click="cancel">取消盘点</el-button>
          </template>
        </div>
        <el-table :data="detail.items" border>
          <el-table-column prop="skuName" label="SKU" min-width="140" />
          <el-table-column prop="bookStock" label="账面库存" width="90" />
          <el-table-column label="实盘数量" width="130">
            <template #default="{ row }">
              <el-input-number v-if="detail.status === 'DRAFT' && isWarehouse" v-model="row.actualStock" :min="0" size="small" style="width: 100px" />
              <span v-else>{{ row.actualStock ?? '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="diff" label="差异" width="80" />
        </el-table>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface StocktakeRow {
  id: number
  stocktakeNo: string
  warehouseId: number
  warehouseName: string
  status: string
  itemCount: number
  remark: string | null
  createdAt: string
  items?: StocktakeItem[]
}

interface StocktakeItem {
  id: number
  skuId: number
  skuName: string
  bookStock: number
  actualStock: number | null
  diff: number | null
}

interface InventoryOption {
  skuId: number
  skuCode: string
  skuName: string
  stock: number
}

const auth = useAuthStore()
const isWarehouse = computed(() => auth.staff?.staffRole === 'WAREHOUSE')
const list = ref<StocktakeRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)
const warehouses = ref<{ id: number; name: string }[]>([])
const skuOptions = ref<InventoryOption[]>([])
const createVisible = ref(false)
const createForm = reactive({ warehouseId: undefined as number | undefined, skuIds: [] as number[], remark: '' })
const detailVisible = ref(false)
const detail = ref<StocktakeRow | null>(null)

function statusLabel(s: string) {
  return s === 'COMPLETED' ? '已完成' : s === 'CANCELLED' ? '已取消' : '草稿'
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<StocktakeRow>>('/erp/stocktakes', { params: { page: page.value, pageSize } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadInventoryOptions() {
  if (!createForm.warehouseId) {
    skuOptions.value = []
    return
  }
  try {
    skuOptions.value = await http.get<InventoryOption[]>('/erp/inventory/options', { params: { warehouseId: createForm.warehouseId } })
  } catch (e) {
    skuOptions.value = []
    ElMessage.error(e instanceof ApiError ? e.message : '加载 SKU 选项失败')
  }
}

function openCreate() {
  Object.assign(createForm, { warehouseId: undefined, skuIds: [], remark: '' })
  skuOptions.value = []
  createVisible.value = true
}

async function create() {
  if (!createForm.warehouseId || !createForm.skuIds.length) {
    ElMessage.warning('请选择仓库和 SKU')
    return
  }
  try {
    await http.post('/erp/stocktakes', { ...createForm })
    ElMessage.success('盘点单已创建')
    createVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '创建失败')
  }
}

async function openDetail(row: StocktakeRow) {
  try {
    detail.value = await http.get<StocktakeRow>(`/erp/stocktakes/${row.id}`)
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

async function saveActual(): Promise<boolean> {
  if (!detail.value) {
    return false
  }
  // 只提交已填写的实盘数量，绝不把空值当成 0 写入
  const items = (detail.value.items ?? [])
    .filter((i) => i.actualStock !== null && i.actualStock !== undefined)
    .map((i) => ({ id: i.id, actualStock: i.actualStock as number }))
  if (!items.length) {
    ElMessage.warning('请先填写实盘数量')
    return false
  }
  try {
    await http.put(`/erp/stocktakes/${detail.value.id}`, { items })
    ElMessage.success('实盘数量已保存')
    await openDetail(detail.value)
    return true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
    return false
  }
}

async function complete() {
  if (!detail.value) {
    return
  }
  const items = detail.value.items ?? []
  if (!items.length || items.some((i) => i.actualStock === null || i.actualStock === undefined)) {
    ElMessage.warning('请先填写所有 SKU 的实盘数量后再完成盘点')
    return
  }
  const saved = await saveActual()
  if (!saved) {
    return
  }
  try {
    await http.post(`/erp/stocktakes/${detail.value.id}/complete`)
    ElMessage.success('盘点已完成')
    await openDetail(detail.value)
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '完成失败')
  }
}

async function cancel() {
  if (!detail.value) return
  try {
    await ElMessageBox.confirm('确认取消该盘点单？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/erp/stocktakes/${detail.value.id}/cancel`)
    ElMessage.success('已取消')
    detailVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(async () => {
  try {
    warehouses.value = await http.get<{ id: number; name: string }[]>('/erp/warehouses')
  } catch {
    // 忽略
  }
  await load()
})
</script>
