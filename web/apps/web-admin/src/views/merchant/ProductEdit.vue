<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button @click="router.push('/merchant/products')">返回列表</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      <el-button v-if="form.id" type="success" :loading="publishing" :disabled="publishing" @click="publish">上架</el-button>
      <el-button v-if="form.id" type="warning" @click="offSale">下架</el-button>
      <el-tag v-if="form.id" :type="form.status === 'ON_SALE' ? 'success' : 'info'">{{ statusLabel(form.status) }}</el-tag>
    </div>
    <el-alert
      v-if="form.id && form.status !== 'ON_SALE'"
      type="info"
      :closable="false"
      show-icon
      title="上架要求：类目为二级类目、至少一个启用且价格大于 0 的 SKU，并且默认仓有可售库存（库存不足时请先入库或设置默认仓）"
      style="margin-bottom: 12px"
    />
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
      <el-form-item label="商品主图">
        <ImageUploader v-model="form.mainImage" trigger-text="上传主图" tip="建议 800×800 白底图，支持 jpg / png / webp，单张不超过 5MB" />
      </el-form-item>
      <el-form-item label="轮播图">
        <ImageUploader v-model="galleryImages" multiple :max="8" trigger-text="上传轮播图" tip="最多 8 张，用于商品详情页轮播展示" />
      </el-form-item>
      <el-form-item label="商品详情">
        <el-input v-model="form.description" type="textarea" :rows="4" />
      </el-form-item>
    </el-form>

    <div class="toolbar">
      <strong>商品规格</strong>
      <el-button size="small" @click="addSpecGroup">添加规格</el-button>
      <span class="hint">填写规格名和规格值（多个值用逗号分隔），系统自动组合生成 SKU 行</span>
    </div>
    <el-alert
      v-if="!specGroups.length"
      type="info"
      :closable="false"
      show-icon
      style="margin-bottom: 12px"
      title="未设置规格时按单个默认 SKU 录入；添加规格后自动生成规格组合"
    />
    <div v-else class="spec-groups">
      <div v-for="(g, gi) in specGroups" :key="gi" class="spec-group">
        <el-input v-model="g.name" placeholder="规格名，如 颜色" class="spec-name" />
        <el-input v-model="g.valuesText" placeholder="规格值，用逗号分隔，如 黑色,白色,蓝色" class="spec-values" />
        <el-button type="danger" text @click="removeSpecGroup(gi)">删除</el-button>
      </div>
    </div>

    <div class="toolbar">
      <strong>SKU 列表</strong>
      <span class="hint">共 {{ skus.length }} 个 SKU</span>
    </div>
    <el-table :data="skus" border>
      <el-table-column label="规格" min-width="130">
        <template #default="{ row }">{{ specLabel(row.specs) }}</template>
      </el-table-column>
      <el-table-column label="SKU 编码" min-width="150">
        <template #default="{ row }"><el-input v-model="row.skuCode" placeholder="留空自动生成" /></template>
      </el-table-column>
      <el-table-column label="SKU 名称" min-width="140">
        <template #default="{ row }"><el-input v-model="row.name" /></template>
      </el-table-column>
      <el-table-column label="图片" width="110">
        <template #default="{ row }">
          <ImageUploader v-model="row.imageUrl" compact trigger-text="上传" />
        </template>
      </el-table-column>
      <el-table-column label="价格" width="130">
        <template #default="{ row }"><el-input v-model="row.price" placeholder="0.00" /></template>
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
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, type CategoryNode, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'
import ImageUploader from '@/components/ImageUploader.vue'

interface SkuRow {
  id?: number
  skuCode: string
  name: string
  specs: Record<string, string>
  price: string | number
  warnStock: number
  status: string
  imageUrl: string
  availableStock?: number
}

interface SpecGroup {
  name: string
  valuesText: string
}

interface SpecDefItem {
  name: string
  values: string[]
}

const route = useRoute()
const router = useRouter()
const saving = ref(false)
const publishing = ref(false)
const categoryOptions = ref<{ id: number; label: string }[]>([])
const specGroups = ref<SpecGroup[]>([])
const skus = ref<SkuRow[]>([])
let syncingFromLoad = false

function splitValues(text: string) {
  return Array.from(new Set(text.split(/[,，、\n]/).map((v) => v.trim()).filter(Boolean)))
}

function validGroups(): SpecDefItem[] {
  return specGroups.value
    .map((g) => ({ name: g.name.trim(), values: splitValues(g.valuesText) }))
    .filter((g) => g.name.length > 0 && g.values.length > 0)
}

const combos = computed<Record<string, string>[]>(() => {
  const groups = validGroups()
  if (!groups.length) {
    return [{}]
  }
  let result: Record<string, string>[] = [{}]
  for (const g of groups) {
    const next: Record<string, string>[] = []
    for (const row of result) {
      for (const v of g.values) {
        next.push({ ...row, [g.name]: v })
      }
    }
    result = next
  }
  return result
})

function specKey(specs: Record<string, string>) {
  return Object.keys(specs).sort().map((k) => `${k}=${specs[k]}`).join('|')
}

function specLabel(specs: Record<string, string>) {
  const vals = Object.values(specs)
  return vals.length ? vals.join(' / ') : '默认规格'
}

function newSkuRow(specs: Record<string, string>): SkuRow {
  return {
    skuCode: '',
    name: specLabel(specs),
    specs,
    price: '',
    warnStock: 0,
    status: 'ENABLE',
    imageUrl: ''
  }
}

function syncSkus() {
  const existing = new Map(skus.value.map((s) => [specKey(s.specs), s]))
  skus.value = combos.value.map((specs) => {
    const row = existing.get(specKey(specs))
    if (row) {
      row.specs = specs
      return row
    }
    return newSkuRow(specs)
  })
}

watch(specGroups, () => {
  if (!syncingFromLoad) {
    syncSkus()
  }
}, { deep: true, flush: 'sync' })

function addSpecGroup() {
  specGroups.value.push({ name: '', valuesText: '' })
}

function removeSpecGroup(index: number) {
  specGroups.value.splice(index, 1)
}

function normalizeSpecGroups(specDef: unknown, rows: SkuRow[]): SpecGroup[] {
  if (Array.isArray(specDef)) {
    const groups: SpecGroup[] = []
    for (const item of specDef) {
      if (item && typeof item === 'object') {
        const g = item as { name?: unknown; values?: unknown }
        const name = typeof g.name === 'string' ? g.name.trim() : ''
        const values = Array.isArray(g.values) ? g.values.map((v) => String(v).trim()).filter(Boolean) : []
        if (name && values.length) {
          groups.push({ name, valuesText: values.join(',') })
        }
      }
    }
    if (groups.length) {
      return groups
    }
  }
  // 旧数据没有 spec_def：从已有 SKU 的 specs 归纳规格组
  const map = new Map<string, string[]>()
  for (const row of rows) {
    for (const [k, v] of Object.entries(row.specs)) {
      const list = map.get(k) ?? []
      if (!list.includes(v)) {
        list.push(v)
      }
      map.set(k, list)
    }
  }
  return Array.from(map, ([name, values]) => ({ name, valuesText: values.join(',') }))
}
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

const galleryImages = computed({
  get: () => form.imagesText.split(',').map((s) => s.trim()).filter((s) => s.length > 0),
  set: (value: string[]) => {
    form.imagesText = value.join(',')
  }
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
  const rows: SkuRow[] = (data.skus ?? []).map((s) => ({
    id: s.id,
    skuCode: s.skuCode,
    name: s.name,
    specs: { ...(s.specs ?? {}) },
    price: s.price,
    warnStock: s.warnStock ?? 0,
    status: s.status ?? 'ENABLE',
    imageUrl: s.imageUrl ?? '',
    availableStock: s.availableStock
  }))
  // 只加载启用中的 SKU 参与规格组合；被停用/移除的规格不再回填到表单，重新添加同名规格会生成新 SKU
  const enabledRows = rows.filter((r) => r.status === 'ENABLE')
  syncingFromLoad = true
  skus.value = enabledRows
  specGroups.value = normalizeSpecGroups(enabledRows.length ? null : data.specDef, enabledRows)
  syncingFromLoad = false
}

async function loadDetail(id: number) {
  try {
    const data = await http.get<SpuItem>(`/merchant/products/${id}`)
    applyDetail(data)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
}

function resetNew() {
  Object.assign(form, {
    id: 0,
    categoryId: undefined,
    name: '',
    subtitle: '',
    mainImage: '',
    imagesText: '',
    description: '',
    status: 'DRAFT'
  })
  syncingFromLoad = true
  specGroups.value = []
  skus.value = [newSkuRow({})]
  syncingFromLoad = false
}

function generateSkuCode(index: number) {
  return `SKU-${Date.now().toString(36).toUpperCase()}-${index + 1}`
}

function buildPayload() {
  if (!form.categoryId) {
    throw new Error('请选择类目')
  }
  if (specGroups.value.some((g) => (g.name.trim() && !splitValues(g.valuesText).length) || (!g.name.trim() && g.valuesText.trim()))) {
    throw new Error('请补全规格名与规格值')
  }
  const groups = validGroups()
  if (new Set(groups.map((g) => g.name)).size !== groups.length) {
    throw new Error('规格名不能重复')
  }
  if (!skus.value.length) {
    throw new Error('至少需要一个 SKU')
  }
  const parsedSkus = skus.value.map((s, index) => {
    if (String(s.price).trim() === '') {
      throw new Error(`规格「${specLabel(s.specs)}」的价格不能为空`)
    }
    const specs = Object.fromEntries(groups.map((g) => [g.name, s.specs[g.name]]).filter(([, v]) => v !== undefined))
    return {
      id: s.id,
      skuCode: s.skuCode.trim() || generateSkuCode(index),
      name: s.name.trim() || specLabel(s.specs),
      specs,
      price: s.price,
      warnStock: s.warnStock,
      status: s.status,
      imageUrl: s.imageUrl || null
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
    specDef: groups,
    skus: parsedSkus
  }
}

async function save(): Promise<boolean> {
  saving.value = true
  try {
    const payload = buildPayload()
    if (form.id) {
      const saved = await http.put<SpuItem & { disabledSkuCodes?: string[] }>(`/merchant/products/${form.id}`, payload)
      const disabled = saved?.disabledSkuCodes ?? []
      ElMessage.success(disabled.length ? `已保存，${disabled.length} 个被移除规格的 SKU 已停用（${disabled.join('、')}）` : '已保存')
      await loadDetail(form.id)
    } else {
      const created = await http.post<SpuItem>('/merchant/products', payload)
      ElMessage.success('已创建')
      form.id = created.id
      form.status = created.status ?? 'DRAFT'
      await router.replace(`/merchant/products/${created.id}`)
      await loadDetail(created.id)
    }
    return true
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : e instanceof Error ? e.message : '保存失败')
    return false
  } finally {
    saving.value = false
  }
}

async function publish() {
  if (publishing.value) {
    return
  }
  publishing.value = true
  try {
    const saved = await save()
    if (!saved) {
      return
    }
    await http.post(`/merchant/products/${form.id}/publish`)
    ElMessage.success('已上架')
    await loadDetail(form.id)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '上架失败')
  } finally {
    publishing.value = false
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

watch(() => route.params.id, async (id) => {
  const num = Number(id)
  if (!num) {
    resetNew()
    return
  }
  if (num !== form.id) {
    await loadDetail(num)
  }
})

onMounted(async () => {
  try {
    await loadCategories()
    const id = Number(route.params.id)
    if (id) {
      await loadDetail(id)
    } else {
      resetNew()
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
})
</script>

<style scoped>
.spec-groups {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-bottom: 16px;
}

.spec-group {
  display: flex;
  align-items: center;
  gap: 8px;
}

.spec-name {
  width: 180px;
  flex-shrink: 0;
}

.spec-values {
  flex: 1;
}

.hint {
  color: var(--color-muted);
  font-size: 12px;
}
</style>
