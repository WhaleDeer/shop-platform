<template>
  <div class="page">
    <div class="card">
      <div class="title">全部分类</div>
      <div v-for="c in categories" :key="c.id" class="cat-group">
        <router-link :to="`/category/${c.id}`" class="cat-parent">{{ c.name }}</router-link>
        <div class="cat-children">
          <router-link v-for="child in c.children ?? []" :key="child.id" :to="`/category/${child.id}`" class="cat-child">
            {{ child.name }}
          </router-link>
        </div>
      </div>
      <el-empty v-if="!categories.length" description="暂无分类" />
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, type CategoryNode } from '@shop/shared'
import { http } from '@/api/http'

const categories = ref<CategoryNode[]>([])

onMounted(async () => {
  try {
    categories.value = await http.get<CategoryNode[]>('/catalog/categories')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
})
</script>

<style scoped>
.title {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 12px;
}

.cat-group {
  padding: 12px 0;
  border-bottom: 1px solid var(--color-border);
}

.cat-group:last-child {
  border-bottom: none;
}

.cat-parent {
  font-weight: 600;
  color: var(--color-text);
}

.cat-children {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.cat-child {
  padding: 4px 12px;
  border-radius: 14px;
  background: #f1f5f9;
  font-size: 13px;
  color: var(--color-muted);
}
</style>
