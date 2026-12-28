<template>
  <div ref="rootRef" class="search-suggest" :class="{ compact, open: panelOpen }">
    <form class="ss-form" @submit.prevent="submit(keyword)">
      <input
        v-model="keyword"
        :placeholder="placeholder ?? '搜索商品，例如：耳机、手机、连衣裙'"
        aria-label="搜索商品"
        autocomplete="off"
        @focus="onFocus"
        @keydown="onKeydown"
      >
      <button type="submit"><AppIcon name="search" />搜索</button>
    </form>

    <div v-if="panelOpen" class="ss-panel" role="listbox">
      <template v-if="!keyword.trim()">
        <div v-if="history.length" class="ss-section">
          <div class="ss-head">
            <span>搜索历史</span>
            <button type="button" class="ss-clear" @click="clearHistory">清空</button>
          </div>
          <div class="ss-chips">
            <button
              v-for="(word, idx) in history"
              :key="`h-${word}`"
              type="button"
              class="ss-chip"
              :class="{ active: activeIndex === idx }"
              @mousedown.prevent
              @click="submit(word)"
            >
              {{ word }}
            </button>
          </div>
        </div>
        <div class="ss-section">
          <div class="ss-head"><span>热门搜索</span></div>
          <div class="ss-chips">
            <button
              v-for="(word, idx) in HOT_WORDS"
              :key="`w-${word}`"
              type="button"
              class="ss-chip"
              :class="{ active: activeIndex === history.length + idx }"
              @mousedown.prevent
              @click="submit(word)"
            >
              {{ word }}
            </button>
          </div>
        </div>
      </template>
      <template v-else>
        <div v-if="suggestLoading" class="ss-state">正在搜索…</div>
        <div v-else-if="suggestError" class="ss-state">{{ suggestError }}</div>
        <template v-else-if="suggestions.length">
          <button
            v-for="(item, idx) in suggestions"
            :key="item.id"
            type="button"
            class="ss-item"
            :class="{ active: activeIndex === idx }"
            @mousedown.prevent
            @click="goProduct(item.id)"
          >
            <span class="ss-item-name">{{ item.name }}</span>
            <span class="ss-item-meta">
              <span class="ss-shop">{{ item.shopName }}</span>
              <span class="ss-price">{{ formatMoney(item.minPrice) }}</span>
            </span>
          </button>
        </template>
        <div v-else class="ss-state">没有匹配商品，按 Enter 搜索全部结果</div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { formatMoney, type PageResult, type SpuItem } from '@shop/shared'
import { http } from '@/api/http'
import AppIcon from '@/components/AppIcon.vue'
import { clearSearchHistory, HOT_WORDS, readSearchHistory, saveSearchHistory } from '@/utils/search'

interface SuggestItem {
  id: number
  name: string
  shopName: string
  minPrice: string
}

const props = defineProps<{
  modelValue: string
  placeholder?: string
  compact?: boolean
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'search', keyword: string): void
}>()

const router = useRouter()
const rootRef = ref<HTMLElement | null>(null)
const panelOpen = ref(false)
const history = ref<string[]>(readSearchHistory())
const suggestions = ref<SuggestItem[]>([])
const suggestLoading = ref(false)
const suggestError = ref('')
const activeIndex = ref(-1)
let debounceTimer: ReturnType<typeof setTimeout> | null = null
let requestSeq = 0

const keyword = computed({
  get: () => props.modelValue,
  set: (value: string) => emit('update:modelValue', value),
})

function onFocus() {
  panelOpen.value = true
  activeIndex.value = -1
  if (keyword.value.trim()) {
    scheduleSuggest()
  }
}

function closePanel() {
  panelOpen.value = false
  activeIndex.value = -1
}

function commitHistory(word: string) {
  history.value = saveSearchHistory(word)
}

function submit(raw: string) {
  const kw = raw.trim()
  keyword.value = kw
  if (kw) {
    commitHistory(kw)
  }
  closePanel()
  emit('search', kw)
}

function clearHistory() {
  clearSearchHistory()
  history.value = []
  activeIndex.value = -1
}

function goProduct(id: number) {
  closePanel()
  router.push(`/product/${id}`)
}

function scheduleSuggest() {
  if (debounceTimer) {
    clearTimeout(debounceTimer)
  }
  const query = keyword.value.trim()
  if (!query) {
    suggestions.value = []
    suggestLoading.value = false
    suggestError.value = ''
    activeIndex.value = -1
    return
  }
  debounceTimer = setTimeout(() => {
    debounceTimer = null
    loadSuggest(query)
  }, 200)
}

async function loadSuggest(query: string) {
  const seq = ++requestSeq
  suggestLoading.value = true
  suggestError.value = ''
  try {
    const data = await http.get<PageResult<SpuItem>>('/catalog/spus', {
      params: { keyword: query, page: 1, pageSize: 6 },
    })
    if (seq !== requestSeq) {
      return
    }
    suggestions.value = data.list.map((item) => ({
      id: item.id,
      name: item.name,
      shopName: item.shopName ?? '',
      minPrice: String(item.minPrice ?? '0'),
    }))
    activeIndex.value = -1
  } catch {
    if (seq !== requestSeq) {
      return
    }
    suggestions.value = []
    suggestError.value = '搜索建议加载失败'
  } finally {
    if (seq === requestSeq) {
      suggestLoading.value = false
    }
  }
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape') {
    closePanel()
    return
  }
  const hasWords = !keyword.value.trim()
  const navWords = [...history.value, ...HOT_WORDS]
  const total = hasWords ? navWords.length : suggestions.value.length
  if (event.key === 'ArrowDown') {
    if (!panelOpen.value) {
      panelOpen.value = true
    }
    if (!total) {
      return
    }
    event.preventDefault()
    activeIndex.value = (activeIndex.value + 1) % total
    return
  }
  if (event.key === 'ArrowUp') {
    if (!total) {
      return
    }
    event.preventDefault()
    activeIndex.value = activeIndex.value <= 0 ? total - 1 : activeIndex.value - 1
    return
  }
  if (event.key === 'Enter') {
    if (panelOpen.value && activeIndex.value >= 0 && activeIndex.value < total) {
      event.preventDefault()
      if (hasWords) {
        submit(navWords[activeIndex.value])
      } else {
        goProduct(suggestions.value[activeIndex.value].id)
      }
      return
    }
    event.preventDefault()
    submit(keyword.value)
  }
}

function onDocumentMousedown(event: MouseEvent) {
  if (rootRef.value && !rootRef.value.contains(event.target as Node)) {
    closePanel()
  }
}

watch(
  () => props.modelValue,
  () => {
    activeIndex.value = -1
    if (!panelOpen.value) {
      return
    }
    if (keyword.value.trim()) {
      scheduleSuggest()
    } else {
      requestSeq++
      suggestions.value = []
      suggestLoading.value = false
      suggestError.value = ''
    }
  }
)

onMounted(() => {
  document.addEventListener('mousedown', onDocumentMousedown)
})

onUnmounted(() => {
  document.removeEventListener('mousedown', onDocumentMousedown)
  if (debounceTimer) {
    clearTimeout(debounceTimer)
  }
  requestSeq++
})
</script>

<style scoped>
.search-suggest {
  position: relative;
  width: 100%;
}

.ss-form {
  display: flex;
  height: 38px;
  border: 2px solid var(--brand);
  border-radius: 3px;
  overflow: hidden;
  background: var(--surface);
}

.ss-form input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: 0;
  padding: 0 12px;
  font-size: var(--font-md);
  color: var(--color-text);
}

.ss-form button {
  width: 82px;
  flex-shrink: 0;
  border: 0;
  background: var(--brand);
  color: var(--surface);
  font-size: 15px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  cursor: pointer;
}

.ss-form button:hover {
  background: var(--brand-dark);
}

.compact .ss-form {
  height: 34px;
}

.compact .ss-form input {
  font-size: var(--font-sm);
}

.compact .ss-form button {
  width: 68px;
  font-size: var(--font-sm);
}

.ss-panel {
  position: absolute;
  left: 0;
  right: 0;
  top: calc(100% + 4px);
  z-index: 80;
  padding: 8px 10px 10px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-md);
  background: var(--surface);
  box-shadow: var(--shadow-card);
}

.ss-section + .ss-section {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed var(--color-border);
}

.ss-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.ss-clear {
  border: 0;
  padding: 0;
  background: transparent;
  color: var(--color-muted);
  font-size: var(--font-xs);
  cursor: pointer;
}

.ss-clear:hover {
  color: var(--brand);
}

.ss-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.ss-chip {
  padding: 3px 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-pill);
  background: var(--surface-subtle);
  color: var(--text-2);
  font-size: var(--font-xs);
  cursor: pointer;
}

.ss-chip:hover,
.ss-chip.active {
  border-color: rgba(225, 37, 27, 0.35);
  background: var(--brand-soft);
  color: var(--brand);
}

.ss-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  width: 100%;
  padding: 7px 6px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  text-align: left;
  cursor: pointer;
}

.ss-item:hover,
.ss-item.active {
  background: var(--brand-soft);
}

.ss-item-name {
  font-size: var(--font-sm);
  color: var(--color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ss-item:hover .ss-item-name,
.ss-item.active .ss-item-name {
  color: var(--brand);
}

.ss-item-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.ss-shop {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ss-price {
  flex-shrink: 0;
  color: var(--brand);
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.ss-state {
  padding: 10px 4px;
  font-size: var(--font-xs);
  color: var(--color-muted);
  text-align: center;
}

@media (max-width: 767px) {
  .ss-form {
    height: 34px;
  }

  .ss-form button {
    width: 64px;
    font-size: var(--font-sm);
  }
}
</style>
