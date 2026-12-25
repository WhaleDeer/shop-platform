<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button @click="router.push('/merchant/products')">返回列表</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      <el-button v-if="form.id" type="success" @click="publish">上架</el-button>
      <el-button v-if="form.id" type="warning" @click="offSale">下架</el-button>
      <el-tag v-if="form.id" :type="form.status === 'ON_SALE' ? 'success' : 'info'">{{ statusLabel(form.status) }}</el-tag>
    </div>
    <el-form :model="form" label-width="100px">
      <el-row :gutter="16">
        <el-col :span="12">
          <el-form-item label="商品名称">
            <el-input v-model="form.name" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="类目">
            <el-select v-model="form.categoryId" placeholder="选择二级类目" style="width: 100%">
              <el-option v-for="c in categoryOptions" :key="c.id" :label="c.label" :value="c.id" />
            </el-select>
          </el-form-item>
        </el-col>
      </el-row>
      <el-form-item label="副标题">
        <el-input v-model="form.subtitle" />
      </el-form-item>
      <el-form-item label="主图 URL">
        <el-input v-model="form.mainImage" placeholder="可上传图片后填入 /uploads/..." />
      </el-form-item>
      <el-form-item label="轮播图 URL">
        <el-input v-model="form.imagesText" placeholder="多个 URL 用英文逗号分隔" />
      </el-form-item>
      <el-form-item label="商品详情">
        <el-input v-model="form.description" type="textarea" :rows="4" />
      </el-form-item>
    </el-form>

    <div class="toolbar">
      <strong>SKU 列表</strong>
      <el-button size="small" type="primary" @click="addSku">添加 SKU</el-button>
    </div>
    <el-table :data="skus" border>
      <el-table-column label="SKU 编码" min-width="150">
        <template #default="{ row }"><el-input v-model="row.skuCode" /></template>
      </el-table-column>
      <el-table-column label="SKU 名称" min-width="140">
        <template #default="{ row }"><el-input v-model="row.name" /></template>
      </el-table-column>
      <el-table-column label="规格 JSON" min-width="160">
        <template #default="{ row }"><el-input v-model="row.specsText" placeholder='{"颜色":"黑"}' /></template>
      </el-table-column>
      <el-table-column label="价格" width="130">
        <template #default="{ row }"><el-input v-model="row.price" /></template>
      </el-table-column>
      <el-table-column label="预警库存" width="110">
        <template #default="{ row }"><el-input-number v-model="row.warnStock" :min="0" :controls="false" style="width: 80px" /></template>
      </el-table-column>
      <el-table-column label="可用库存" width="90">
        <template #default="{ row }">{{ row.availableStock ?? '-' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ENABLE' ? 'success' : 'info'">{{ row.status === 'ENABLE' ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button v-if="row.id" size="small" @click="toggleSku(row)">{{ row.status === 'ENABLE' ? '停用' : '启用' }}</el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type CategoryNode, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'

interface SkuRow {
  id?: number
  skuCode: string
  name: string
  specsText: string
  price: string | number
  warnStock: number
  status: string
  availableStock?: number
}

const route = useRoute()
const router = useRouter()
const saving = ref(false)
const categoryOptions = ref<{ id: number; label: string }[]>([])
const skus = ref<SkuRow[]>([])
const form = reactive({
  id: 0,
  categoryId: undefined as number | undefined,
  name: '',
  subtitle: '',
  mainImage: '',
  imagesText: '',
  description: '',
  status: 'DRAFT'
})

function statusLabel(s: string) {
  return s === 'ON_SALE' ? '在售' : s === 'DRAFT' ? '草稿' : '已下架'
}

async function loadCategories() {
  const tree = await http.get<CategoryNode[]>('/catalog/categories')
  const options: { id: number; label: string }[] = []
  for (const parent of tree) {
    for (const child of parent.children ?? []) {
      options.push({ id: child.id, label: `${parent.name} / ${child.name}` })
    }
  }
  categoryOptions.value = options
}

function applyDetail(data: SpuItem) {
  form.id = data.id
  form.categoryId = data.categoryId
  form.name = data.name
  form.subtitle = data.subtitle ?? ''
  form.mainImage = data.mainImage ?? ''
  form.imagesText = (data.images ?? []).join(',')
  form.description = data.description ?? ''
  form.status = data.status
  skus.value = (data.skus ?? []).map((s) => ({
    id: s.id,
    skuCode: s.skuCode,
    name: s.name,
    specsText: JSON.stringify(s.specs ?? {}),
    price: s.price,
    warnStock: s.warnStock ?? 0,
    status: s.status ?? 'ENABLE',
    availableStock: s.availableStock
  }))
}

async function loadDetail(id: number) {
  try {
    const data = await http.get<SpuItem>(`/merchant/products/${id}`)
    applyDetail(data)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

function addSku() {
  skus.value.push({ skuCode: '', name: '', specsText: '{}', price: '', warnStock: 0, status: 'ENABLE' })
}

function buildPayload() {
  if (!form.categoryId) {
    throw new Error('请选择类目')
  }
  const parsedSkus = skus.value.map((s) => {
    let specs: Record<string, string> = {}
    try {
      const raw = s.specsText.trim() || '{}'
      const parsed: unknown = JSON.parse(raw)
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        specs = parsed as Record<string, string>
      }
    } catch {
      throw new Error(`SKU ${s.skuCode || s.name} 的规格 JSON 格式错误`)
    }
    return {
      id: s.id,
      skuCode: s.skuCode,
      name: s.name,
      specs,
      price: s.price,
      warnStock: s.warnStock,
      status: s.status
    }
  })
  return {
    categoryId: form.categoryId,
    name: form.name,
    subtitle: form.subtitle,
    mainImage: form.mainImage || null,
    images: form.imagesText.split(',').map((s) => s.trim()).filter(Boolean),
    description: form.description,
    attrs: {},
    specDef: [],
    skus: parsedSkus
  }
}

async function save() {
  saving.value = true
  try {
    const payload = buildPayload()
    if (form.id) {
      await http.put(`/merchant/products/${form.id}`, payload)
      ElMessage.success('已保存')
      await loadDetail(form.id)
    } else {
      const created = await http.post<SpuItem>('/merchant/products', payload)
      ElMessage.success('已创建')
      await router.replace(`/merchant/products/${created.id}`)
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function publish() {
  try {
    await save()
    await http.post(`/merchant/products/${form.id}/publish`)
    ElMessage.success('已上架')
    await loadDetail(form.id)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '上架失败')
  }
}

async function offSale() {
  try {
    await http.post(`/merchant/products/${form.id}/off-sale`)
    ElMessage.success('已下架')
    await loadDetail(form.id)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '下架失败')
  }
}

async function toggleSku(row: SkuRow) {
  if (!row.id) {
    return
  }
  const next = row.status === 'ENABLE' ? 'DISABLE' : 'ENABLE'
  try {
    await http.put(`/merchant/skus/${row.id}/status`, { status: next })
    row.status = next
    ElMessage.success('已更新')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

onMounted(async () => {
  try {
    await loadCategories()
    const id = Number(route.params.id)
    if (id) {
      await loadDetail(id)
    } else {
      addSku()
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
})
</script>
