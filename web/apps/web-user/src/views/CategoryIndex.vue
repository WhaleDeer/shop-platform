<template>
  <div class="page category-page" v-loading="loading">
    <div class="page-head"><h2>全部分类</h2><span>按类目浏览商品</span></div>

    <div v-if="categories.length" class="cat-layout">
      <aside class="cat-nav">
        <button
          v-for="c in categories"
          :key="c.id"
          type="button"
          class="cat-nav-item"
          :class="{ active: activeCategory?.id === c.id }"
          @click="selectCategory(c)"
        >
          <span>{{ c.name }}</span>
          <AppIcon name="chev" />
        </button>
      </aside>

      <div v-if="activeCategory" class="cat-panel">
        <div class="cat-panel-head">
          <router-link :to="`/category/${activeCategory.id}`" class="cat-parent-link">
            {{ activeCategory.name }}<AppIcon name="chev" />
          </router-link>
          <span class="muted">查看该类目全部商品</span>
        </div>
        <div v-if="(activeCategory.children ?? []).length" class="cat-grid">
          <router-link
            v-for="ch in activeCategory.children"
            :key="ch.id"
            :to="`/category/${ch.id}`"
            class="cat-card"
          >
            <span class="cat-card-name">{{ ch.name }}</span>
            <span class="cat-card-go">进入<AppIcon name="chev" /></span>
          </router-link>
        </div>
        <el-empty v-else description="该分类下暂无子分类" :image-size="60" />
      </div>
    </div>

    <el-empty v-else-if="!loading" description="暂无分类" />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, type CategoryNode } from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'

const categories = ref<CategoryNode[]>([])
const activeId = ref<number | null>(null)
const loading = ref(false)
const activeCategory = computed(() => categories.value.find((c) => c.id === activeId.value) ?? categories.value[0] ?? null)

function selectCategory(c: CategoryNode) {
  activeId.value = c.id
}

onMounted(async () => {
  loading.value = true
  try {
    categories.value = await http.get<CategoryNode[]>('/catalog/categories')
    activeId.value = categories.value[0]?.id ?? null
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.cat-layout {
  display: grid;
  grid-template-columns: 190px minmax(0, 1fr);
  gap: 12px;
  align-items: start;
}

.cat-nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.cat-nav-item {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding: 10px 12px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: var(--text-2);
  font-size: var(--font-sm);
  text-align: left;
  cursor: pointer;
}

.cat-nav-item .app-icon {
  font-size: 11px;
  color: var(--text-4);
}

.cat-nav-item:hover {
  color: var(--brand);
  background: var(--brand-soft);
}

.cat-nav-item.active {
  background: var(--brand-light);
  color: var(--brand);
  font-weight: 700;
}

.cat-nav-item.active::before {
  content: "";
  position: absolute;
  left: 0;
  top: 25%;
  bottom: 25%;
  width: 3px;
  border-radius: 2px;
  background: var(--brand);
}

.cat-panel {
  padding: 14px 16px 16px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  min-height: 240px;
}

.cat-panel-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 12px;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--color-border);
}

.cat-parent-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-lg);
  font-weight: 700;
  color: var(--color-text);
}

.cat-parent-link:hover {
  color: var(--brand);
}

.cat-parent-link .app-icon {
  font-size: 13px;
  color: var(--brand);
}

.cat-panel-head .muted {
  font-size: var(--font-xs);
}

.cat-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 10px;
}

.cat-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 16px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface-subtle);
  transition: border-color 0.18s, box-shadow 0.18s, background 0.18s;
}

.cat-card:hover {
  border-color: rgba(225, 37, 27, 0.3);
  background: var(--brand-soft);
  box-shadow: 0 4px 14px rgba(225, 37, 27, 0.08);
}

.cat-card-name {
  font-size: var(--font-md);
  font-weight: 600;
}

.cat-card-go {
  display: inline-flex;
  align-items: center;
  gap: 1px;
  font-size: var(--font-xs);
  color: var(--brand);
  white-space: nowrap;
}

.cat-card-go .app-icon {
  font-size: 10px;
}

@media (max-width: 767px) {
  .cat-layout {
    display: block;
  }

  .cat-nav {
    flex-direction: row;
    gap: 4px;
    margin-bottom: 8px;
    padding: 6px;
    overflow-x: auto;
  }

  .cat-nav-item {
    flex-shrink: 0;
    padding: 8px 12px;
    gap: 4px;
    white-space: nowrap;
  }

  .cat-nav-item .app-icon {
    display: none;
  }

  .cat-nav-item.active::before {
    display: none;
  }

  .cat-panel {
    min-height: 180px;
    padding: 11px;
  }

  .cat-parent-link {
    font-size: var(--font-md);
  }

  .cat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 8px;
  }

  .cat-card {
    padding: 12px 10px;
  }

  .cat-card-name {
    font-size: var(--font-sm);
  }
}
</style>
