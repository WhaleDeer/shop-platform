<template>
  <div class="page-card">
    <div class="toolbar">
      <el-select v-model="type" placeholder="全部类型" clearable style="width: 150px" @change="search">
        <el-option v-for="t in allowedTypes" :key="t" :label="STOCK_MOVEMENT_TYPE[t] ?? t" :value="t" />
      </el-select>
      <el-select v-model="warehouseId" placeholder="全部仓库" clearable style="width: 150px" @change="search">
        <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column prop="movementNo" label="流水号" width="200" />
      <el-table-column label="类型" width="100">
        <template #default="{ row }">{{ STOCK_MOVEMENT_TYPE[row.type] ?? row.type }}</template>
      </el-table-column>
      <el-table-column prop="warehouseName" label="仓库" width="90" />
      <el-table-column prop="skuName" label="SKU" min-width="140" />
      <el-table-column prop="quantity" label="数量" width="80" />
      <el-table-column prop="beforeStock" label="变动前" width="80" />
      <el-table-column prop="afterStock" label="变动后" width="80" />
      <el-table-column prop="remark" label="备注" min-width="140" />
    </el-table>
    <div class="pager">
      <el-pagination v-model:current-page="page" :page-size="pageSize" :total="total" layout="total, prev, pager, next" @current-change="load" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, STOCK_MOVEMENT_TYPE, formatTime, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface MovementRow {
  id: number
  movementNo: string
  type: string
  warehouseName: string
  skuName: string
  quantity: number
  beforeStock: number
  afterStock: number
  remark: string | null
  createdAt: string
}

const route = useRoute()
const allowedTypes = computed(() => (route.meta.types as string[] | undefined) ?? Object.keys(STOCK_MOVEMENT_TYPE))
const type = ref(typeof route.meta.defaultType === 'string' ? route.meta.defaultType : '')
const warehouseId = ref<number | undefined>(undefined)
const warehouses = ref<{ id: number; name: string }[]>([])
const list = ref<MovementRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const params: Record<string, string | number> = { page: page.value, pageSize }
    if (type.value) params.type = type.value
    if (warehouseId.value) params.warehouseId = warehouseId.value
    const data = await http.get<PageResult<MovementRow>>('/erp/inventory/movements', { params })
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

watch(() => route.fullPath, () => {
  type.value = typeof route.meta.defaultType === 'string' ? route.meta.defaultType : ''
  warehouseId.value = undefined
  page.value = 1
  load()
})

onMounted(async () => {
  try {
    warehouses.value = await http.get<{ id: number; name: string }[]>('/erp/warehouses')
  } catch {
    // 忽略
  }
  await load()
})
</script>
