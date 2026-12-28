<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="status" placeholder="全部状态" clearable style="width: 150px" @change="search">
        <el-option v-for="(label, key) in PURCHASE_STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
      <el-button v-if="isPurchaser" type="success" @click="openCreate">新建采购单</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="poNo" label="采购单号" width="200" />
      <el-table-column prop="supplierName" label="供应商" min-width="120" />
      <el-table-column prop="warehouseName" label="入库仓库" width="100" />
      <el-table-column label="总金额" width="110">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.totalAmount) }}</span></template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <el-tag>{{ PURCHASE_STATUS[row.status] ?? row.status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="创建时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button size="small" @click="openDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>

    <el-dialog v-model="createVisible" title="新建采购单" width="640px">
      <el-form label-width="90px">
        <el-form-item label="供应商">
          <el-select v-model="createForm.supplierId" style="width: 100%">
            <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="仓库">
          <el-select v-model="createForm.warehouseId" style="width: 100%">
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="采购明细">
          <div style="width: 100%">
            <div v-for="(item, idx) in createForm.items" :key="idx" class="item-row">
              <el-select v-model="item.skuId" placeholder="SKU" style="width: 220px">
                <el-option v-for="s in skuOptions" :key="s.skuId" :label="`${s.spuName ? `${s.spuName} / ` : ''}${s.skuName}（${s.skuCode}）`" :value="s.skuId" />
              </el-select>
              <el-input-number v-model="item.quantity" :min="1" size="small" />
              <el-input v-model="item.unitCost" placeholder="单价" style="width: 100px" />
              <el-button link type="danger" @click="createForm.items.splice(idx, 1)">删除</el-button>
            </div>
            <el-button size="small" @click="createForm.items.push({ skuId: undefined, quantity: 1, unitCost: '' })">添加明细</el-button>
          </div>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="createForm.remark" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" @click="create">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="采购单详情" width="680px">
      <template v-if="detail">
        <div class="toolbar">
          <span>{{ detail.poNo }}</span>
          <el-tag>{{ PURCHASE_STATUS[detail.status] ?? detail.status }}</el-tag>
          <el-button v-if="detail.status === 'DRAFT' && isPurchaser" size="small" type="primary" @click="action('submit')">提交</el-button>
          <el-button v-if="detail.status === 'SUBMITTED' && isFinance" size="small" type="success" @click="action('approve')">审批</el-button>
          <el-button v-if="(detail.status === 'DRAFT' || detail.status === 'SUBMITTED') && isPurchaser" size="small" type="danger" @click="action('cancel')">取消</el-button>
          <el-button v-if="(detail.status === 'APPROVED' || detail.status === 'PARTIAL_RECEIVED') && isWarehouse" size="small" type="primary" @click="openReceive">收货</el-button>
          <el-button v-if="(detail.status === 'APPROVED' || detail.status === 'PARTIAL_RECEIVED') && (isPurchaser || isFinance)" size="small" type="danger" @click="action('close')">关闭剩余</el-button>
        </div>
        <el-table :data="detail.items" border>
          <el-table-column prop="skuName" label="SKU" min-width="140" />
          <el-table-column prop="quantity" label="采购数量" width="90" />
          <el-table-column prop="receivedQuantity" label="已收" width="80" />
          <el-table-column label="单价" width="90">
            <template #default="{ row }">{{ formatMoney(row.unitCost) }}</template>
          </el-table-column>
          <el-table-column label="金额" width="100">
            <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
          </el-table-column>
          <el-table-column v-if="receiveMode" label="本次收货" width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.receiveQty" :min="0" :max="row.quantity - row.receivedQuantity" size="small" style="width: 100px" />
            </template>
          </el-table-column>
        </el-table>
        <div v-if="receiveMode" style="margin-top: 10px; text-align: right">
          <el-button size="small" @click="receiveMode = false">取消</el-button>
          <el-button size="small" type="primary" @click="submitReceive">确认收货</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, PURCHASE_STATUS, formatMoney, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface PurchaseRow {
  id: number
  poNo: string
  supplierName: string
  warehouseName: string
  totalAmount: string
  status: string
  createdAt: string
  items?: PurchaseItem[]
}

interface PurchaseItem {
  id: number
  skuId: number
  skuName: string
  quantity: number
  receivedQuantity: number
  unitCost: string
  amount: string
  receiveQty?: number
}

interface InventoryOption {
  skuId: number
  skuCode: string
  skuName: string
  spuName?: string
  status?: string
}

const auth = useAuthStore()
const isPurchaser = computed(() => auth.staff?.staffRole === 'PURCHASER')
const isFinance = computed(() => auth.staff?.staffRole === 'FINANCE')
const isWarehouse = computed(() => auth.staff?.staffRole === 'WAREHOUSE')
const list = ref<PurchaseRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const status = ref('')
const loading = ref(false)
const suppliers = ref<{ id: number; name: string; status?: string }[]>([])
const warehouses = ref<{ id: number; name: string; status?: string }[]>([])
const skuOptions = ref<InventoryOption[]>([])
const createVisible = ref(false)
const createForm = reactive({
  supplierId: undefined as number | undefined,
  warehouseId: undefined as number | undefined,
  remark: '',
  items: [{ skuId: undefined as number | undefined, quantity: 1, unitCost: '' }]
})
const detailVisible = ref(false)
const detail = ref<PurchaseRow | null>(null)
const receiveMode = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<PurchaseRow>>('/erp/purchase-orders', { params: { page: page.value, pageSize, status: status.value } })
    list.value = data.list
    total.value = data.total
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

async function openCreate() {
  try {
    const [sup, wh, skus] = await Promise.all([
      http.get<{ id: number; name: string; status?: string }[]>('/erp/suppliers'),
      http.get<{ id: number; name: string; status?: string }[]>('/erp/warehouses'),
      http.get<InventoryOption[]>('/erp/skus')
    ])
    suppliers.value = sup.filter((s) => !s.status || s.status === 'ENABLE')
    warehouses.value = wh.filter((w) => !w.status || w.status === 'ENABLE')
    skuOptions.value = skus.filter((s) => !s.status || s.status === 'ENABLE')
    Object.assign(createForm, { supplierId: undefined, warehouseId: undefined, remark: '', items: [{ skuId: undefined, quantity: 1, unitCost: '' }] })
    createVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载选项失败')
  }
}

async function create() {
  if (!createForm.supplierId || !createForm.warehouseId) {
    ElMessage.warning('请选择供应商和仓库')
    return
  }
  if (!createForm.items.length) {
    ElMessage.warning('请至少添加一条采购明细')
    return
  }
  if (createForm.items.some((i) => !i.skuId)) {
    ElMessage.warning('请选择每条明细的 SKU')
    return
  }
  const skuIds = createForm.items.map((i) => i.skuId)
  if (new Set(skuIds).size !== skuIds.length) {
    ElMessage.warning('采购明细存在重复 SKU，请合并数量')
    return
  }
  if (createForm.items.some((i) => !/^\d+(\.\d{1,2})?$/.test(String(i.unitCost).trim()) || Number(i.unitCost) <= 0)) {
    ElMessage.warning('采购单价必须大于 0，最多两位小数')
    return
  }
  try {
    await http.post('/erp/purchase-orders', {
      ...createForm,
      items: createForm.items.map((i) => ({ ...i, unitCost: String(i.unitCost).trim() }))
    })
    ElMessage.success('采购单已创建')
    createVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '创建失败')
  }
}

async function openDetail(row: PurchaseRow) {
  try {
    detail.value = await http.get<PurchaseRow>(`/erp/purchase-orders/${row.id}`)
    receiveMode.value = false
    detailVisible.value = true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

async function action(name: string) {
  if (!detail.value) return
  const actionLabel: Record<string, string> = { approve: '审批通过', cancel: '取消采购单', close: '关闭剩余未收部分（已收部分保留）' }
  if (name === 'approve' || name === 'cancel' || name === 'close') {
    try {
      await ElMessageBox.confirm(`确认${actionLabel[name] ?? '执行操作'}？`, '提示', { type: 'warning' })
    } catch {
      return
    }
  }
  try {
    detail.value = await http.post<PurchaseRow>(`/erp/purchase-orders/${detail.value.id}/${name}`)
    ElMessage.success(name === 'close' ? '已关闭剩余未收部分' : '操作成功')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

function openReceive() {
  if (!detail.value) return
  for (const item of detail.value.items ?? []) {
    item.receiveQty = item.quantity - item.receivedQuantity
  }
  receiveMode.value = true
}

async function submitReceive() {
  if (!detail.value) return
  const items = (detail.value.items ?? [])
    .filter((i) => (i.receiveQty ?? 0) > 0)
    .map((i) => ({ itemId: i.id, quantity: i.receiveQty }))
  if (!items.length) {
    ElMessage.warning('请填写收货数量')
    return
  }
  try {
    detail.value = await http.post<PurchaseRow>(`/erp/purchase-orders/${detail.value.id}/receive`, { items })
    receiveMode.value = false
    ElMessage.success('收货成功')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '收货失败')
  }
}

onMounted(load)
</script>

<style scoped>
.item-row {
  display: flex;
  gap: 8px;
  align-items: center;
  margin-bottom: 6px;
}
</style>
