<template>
  <div class="page-card">
    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="商品名称" style="width: 220px" clearable @keyup.enter="search" />
      <el-select v-model="query.status" placeholder="状态" clearable style="width: 140px">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="在售" value="ON_SALE" />
        <el-option label="已下架" value="OFF_SALE" />
      </el-select>
      <el-button type="primary" @click="search">查询</el-button>
      <el-button type="success" @click="router.push('/merchant/products/new')">新建商品</el-button>
    </div>
    <el-table :data="list" v-loading="loading" border>
      <el-table-column prop="id" label="ID" width="70" />
      <el-table-column label="主图" width="76">
        <template #default="{ row }">
          <img v-if="row.mainImage" :src="row.mainImage" :alt="row.name" class="thumb-mini" />
          <span v-else class="muted">-</span>
        </template>
      </el-table-column>
      <el-table-column prop="name" label="商品名称" min-width="180" />
      <el-table-column prop="categoryName" label="类目" width="110" />
      <el-table-column label="价格" width="130">
        <template #default="{ row }">
          <span class="money">{{ formatMoney(row.minPrice) }}<template v-if="row.maxPrice && row.maxPrice !== row.minPrice"> ~ {{ formatMoney(row.maxPrice) }}</template></span>
        </template>
      </el-table-column>
      <el-table-column prop="skuCount" label="SKU 数" width="90" />
      <el-table-column prop="totalStock" label="总库存" width="90" />
      <el-table-column label="默认仓可售" width="120">
        <template #default="{ row }">
          <span :class="{ 'stock-zero': Number(row.defaultStock ?? 0) <= 0 }">{{ row.defaultStock ?? 0 }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="salesCount" label="销量" width="80" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ON_SALE' ? 'success' : row.status === 'DRAFT' ? 'info' : 'warning'">{{ statusLabel(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200">
        <template #default="{ row }">
          <el-button size="small" @click="router.push(`/merchant/products/${row.id}`)">编辑</el-button>
          <el-button v-if="row.status !== 'ON_SALE'" size="small" type="success" :loading="publishingId === row.id" :disabled="publishingId !== null" @click="publish(row)">上架</el-button>
          <el-button v-else size="small" type="warning" @click="offSale(row)">下架</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        :page-size="query.pageSize"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="load"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, formatMoney, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'

const router = useRouter()
const list = ref<SpuItem[]>([])
const total = ref(0)
const loading = ref(false)
const publishingId = ref<number | null>(null)
const query = reactive({ keyword: '', status: '', page: 1, pageSize: 10 })

function statusLabel(s: string) {
  return s === 'ON_SALE' ? '在售' : s === 'DRAFT' ? '草稿' : '已下架'
}

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<SpuItem>>('/merchant/products', { params: { ...query } })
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

async function publish(row: SpuItem) {
  if (publishingId.value !== null) {
    return
  }
  publishingId.value = row.id
  try {
    await http.post(`/merchant/products/${row.id}/publish`)
    ElMessage.success('已上架')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '上架失败')
  } finally {
    publishingId.value = null
  }
}

async function offSale(row: SpuItem) {
  try {
    await ElMessageBox.confirm(`确认下架「${row.name}」？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.post(`/merchant/products/${row.id}/off-sale`)
    ElMessage.success('已下架')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '下架失败')
  }
}

onMounted(load)
</script>

<style scoped>
.stock-zero {
  color: #dc2626;
  font-weight: 600;
}
</style>

<style scoped>
.thumb-mini {
  width: 40px;
  height: 40px;
  border-radius: 6px;
  object-fit: cover;
  border: 1px solid var(--color-border);
  display: block;
}
</style>
