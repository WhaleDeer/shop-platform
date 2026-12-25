<template>
  <div class="page-card">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate(null)">新增一级类目</el-button>
    </div>
    <el-table :data="tree" v-loading="loading" row-key="id" :tree-props="{ children: 'children' }" border>
      <el-table-column prop="name" label="类目名称" min-width="200" />
      <el-table-column prop="level" label="层级" width="80">
        <template #default="{ row }">{{ row.level === 1 ? '一级' : '二级' }}</template>
      </el-table-column>
      <el-table-column prop="sort" label="排序" width="80" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="row.status === 'ENABLE' ? 'success' : 'info'">{{ row.status === 'ENABLE' ? '启用' : '停用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="240">
        <template #default="{ row }">
          <el-button v-if="row.level === 1" size="small" @click="openCreate(row)">添加子类</el-button>
          <el-button size="small" @click="openEdit(row)">编辑</el-button>
          <el-button size="small" type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="dialogVisible" :title="form.id ? '编辑类目' : '新增类目'" width="420px">
      <el-form label-width="80px">
        <el-form-item label="名称">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="form.status" style="width: 100%">
            <el-option label="启用" value="ENABLE" />
            <el-option label="停用" value="DISABLE" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, type CategoryNode } from '@shop/shared'
import { http } from '@/api/http'

const tree = ref<CategoryNode[]>([])
const loading = ref(false)
const saving = ref(false)
const dialogVisible = ref(false)
const form = reactive({ id: 0, parentId: null as number | null, name: '', sort: 0, status: 'ENABLE' })

async function load() {
  loading.value = true
  try {
    tree.value = await http.get<CategoryNode[]>('/admin/categories')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate(parent: CategoryNode | null) {
  Object.assign(form, { id: 0, parentId: parent?.id ?? null, name: '', sort: 0, status: 'ENABLE' })
  dialogVisible.value = true
}

function openEdit(row: CategoryNode) {
  Object.assign(form, { id: row.id, parentId: row.parentId, name: row.name, sort: row.sort, status: row.status })
  dialogVisible.value = true
}

async function save() {
  saving.value = true
  try {
    const payload = { parentId: form.parentId, name: form.name, sort: form.sort, status: form.status }
    if (form.id) {
      await http.put(`/admin/categories/${form.id}`, payload)
    } else {
      await http.post('/admin/categories', payload)
    }
    ElMessage.success('已保存')
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function remove(row: CategoryNode) {
  try {
    await ElMessageBox.confirm(`确认删除类目「${row.name}」？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.delete(`/admin/categories/${row.id}`)
    ElMessage.success('已删除')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '删除失败')
  }
}

onMounted(load)
</script>
