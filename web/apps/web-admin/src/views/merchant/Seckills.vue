<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">提交秒杀活动</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column prop="spuName" label="商品" min-width="160" />
      <el-table-column prop="skuName" label="SKU" min-width="110" />
      <el-table-column label="原价" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.originalPrice) }}</span></template>
      </el-table-column>
      <el-table-column label="秒杀价" width="100">
        <template #default="{ row }"><span class="money">{{ formatMoney(row.seckillPrice) }}</span></template>
      </el-table-column>
      <el-table-column label="库存/已售" width="100">
        <template #default="{ row }">{{ row.seckillStock }} / {{ row.soldCount }}</template>
      </el-table-column>
      <el-table-column prop="perUserLimit" label="限购" width="70" />
      <el-table-column label="活动时间" width="240">
        <template #default="{ row }">{{ formatTime(row.startTime) }} ~ {{ formatTime(row.endTime) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'APPROVED' ? 'success' : row.status === 'PENDING' ? 'warning' : row.status === 'REJECTED' ? 'danger' : 'info'">
            {{ SECKILL_STATUS[row.status] ?? row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="100">
        <template #default="{ row }">
          <el-button v-if="row.status === 'PENDING' || row.status === 'APPROVED'" size="small" type="danger" @click="stop(row)">停止</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" title="提交秒杀活动" width="520px">
      <el-form :model="form" label-width="100px">
        <el-form-item label="商品 SKU">
          <el-select v-model="selectedSku" placeholder="选择本店 SKU" style="width: 100%" @change="onSkuChange">
            <el-option v-for="s in skuOptions" :key="s.skuId" :label="`${s.spuName} / ${s.skuName}（${formatMoney(s.price)}）`" :value="s.skuId" />
          </el-select>
        </el-form-item>
        <el-form-item label="秒杀价"><el-input v-model="form.seckillPrice" /></el-form-item>
        <el-form-item label="秒杀库存"><el-input-number v-model="form.seckillStock" :min="1" /></el-form-item>
        <el-form-item label="每人限购"><el-input-number v-model="form.perUserLimit" :min="1" /></el-form-item>
        <el-form-item label="开始时间"><el-date-picker v-model="form.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss+08:00" style="width: 100%" /></el-form-item>
        <el-form-item label="结束时间"><el-date-picker v-model="form.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss+08:00" style="width: 100%" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="create">提交审核</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, SECKILL_STATUS, formatMoney, formatTime, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'

interface SeckillRow {
  id: number
  spuName: string
  skuName: string
  originalPrice: string
  seckillPrice: string
  seckillStock: number
  soldCount: number
  perUserLimit: number
  startTime: string
  endTime: string
  status: string
}

interface SkuOption {
  spuId: number
  skuId: number
  spuName: string
  skuName: string
  price: string
}

const list = ref<SeckillRow[]>([])
const skuOptions = ref<SkuOption[]>([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const selectedSku = ref<number | undefined>(undefined)
const form = reactive({ seckillPrice: '', seckillStock: 5, perUserLimit: 1, startTime: '', endTime: '' })

async function load() {
  loading.value = true
  try {
    list.value = await http.get<SeckillRow[]>('/merchant/seckills')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadSkus() {
  const data = await http.get<PageResult<SpuItem>>('/merchant/products', { params: { status: 'ON_SALE', pageSize: 100 } })
  const options: SkuOption[] = []
  for (const spu of data.list) {
    const detail = await http.get<SpuItem>(`/merchant/products/${spu.id}`)
    for (const sku of detail.skus ?? []) {
      if (sku.status === 'ENABLE' && sku.id) {
        options.push({ spuId: spu.id, skuId: sku.id, spuName: spu.name, skuName: sku.name, price: String(sku.price) })
      }
    }
  }
  skuOptions.value = options
}

async function openCreate() {
  Object.assign(form, { seckillPrice: '', seckillStock: 5, perUserLimit: 1, startTime: '', endTime: '' })
  selectedSku.value = undefined
  try {
    await loadSkus()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载商品失败')
  }
  dialogVisible.value = true
}

function onSkuChange(value: number) {
  const sku = skuOptions.value.find((s) => s.skuId === value)
  if (sku) {
    const price = Number(sku.price)
    form.seckillPrice = (Math.max(0.01, price * 0.5)).toFixed(2)
  }
}

async function create() {
  const sku = skuOptions.value.find((s) => s.skuId === selectedSku.value)
  if (!sku) {
    ElMessage.warning('请选择 SKU')
    return
  }
  saving.value = true
  try {
    await http.post('/merchant/seckills', { spuId: sku.spuId, skuId: sku.skuId, ...form })
    ElMessage.success('已提交审核')
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '提交失败')
  } finally {
    saving.value = false
  }
}

async function stop(row: SeckillRow) {
  try {
    await ElMessageBox.confirm('确认停止该秒杀活动？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/merchant/seckills/${row.id}/stop`)
    ElMessage.success('已停止')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(load)
</script>
