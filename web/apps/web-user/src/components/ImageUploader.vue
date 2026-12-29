<template>
  <div class="uploader" :class="{ compact }">
    <div v-if="urls.length" class="uploader-list">
      <div v-for="(url, index) in urls" :key="`${url}-${index}`" class="uploader-item">
        <img :src="url" :alt="alt">
        <button type="button" class="uploader-remove" aria-label="移除图片" @click="removeAt(index)">×</button>
      </div>
    </div>
    <label v-if="!atLimit" class="uploader-trigger" :class="{ disabled: disabled || uploading }">
      <input
        type="file"
        accept="image/jpeg,image/png,image/webp"
        :multiple="multiple"
        :disabled="disabled || uploading"
        hidden
        @change="onChange"
      >
      <span>{{ uploading ? '上传中...' : triggerText }}</span>
    </label>
    <div v-if="tip" class="uploader-tip">{{ tip }}</div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError } from '@shop/shared'
import { http } from '@/api/http'

const props = withDefaults(defineProps<{
  modelValue?: string | string[] | null
  multiple?: boolean
  max?: number
  triggerText?: string
  tip?: string
  alt?: string
  disabled?: boolean
  compact?: boolean
}>(), {
  modelValue: '',
  multiple: false,
  max: 1,
  triggerText: '上传图片',
  tip: '',
  alt: '图片预览',
  disabled: false,
  compact: false
})

const emit = defineEmits<{ (e: 'update:modelValue', value: string | string[]): void }>()

const uploading = ref(false)
const urls = computed(() => {
  if (Array.isArray(props.modelValue)) {
    return props.modelValue.filter((u): u is string => typeof u === 'string' && u.length > 0)
  }
  return props.modelValue ? [props.modelValue] : []
})
const limit = computed(() => Math.max(1, props.multiple ? props.max : 1))
const atLimit = computed(() => urls.value.length >= limit.value)

function update(next: string[]) {
  if (props.multiple) {
    emit('update:modelValue', next)
  } else {
    emit('update:modelValue', next[0] ?? '')
  }
}

function removeAt(index: number) {
  const next = urls.value.filter((_, i) => i !== index)
  update(next)
}

function validFile(file: File): boolean {
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    ElMessage.warning('仅支持 jpg / png / webp 图片')
    return false
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.warning('单张图片不能超过 5MB')
    return false
  }
  return true
}

async function onChange(event: Event) {
  const input = event.target as HTMLInputElement
  const selected = Array.from(input.files ?? [])
  input.value = ''
  if (!selected.length || uploading.value) {
    return
  }
  const available = limit.value - urls.value.length
  if (available <= 0) {
    ElMessage.warning(`最多上传 ${limit.value} 张图片`)
    return
  }
  const files = selected.filter(validFile).slice(0, available)
  if (!files.length) {
    return
  }
  if (selected.length > files.length) {
    ElMessage.warning(`最多上传 ${limit.value} 张图片，已选取可上传部分`)
  }
  uploading.value = true
  const uploaded: string[] = []
  try {
    for (const file of files) {
      const formData = new FormData()
      formData.append('file', file)
      const res = await http.post<{ url: string }>('/files', formData)
      if (res?.url) {
        uploaded.push(res.url)
      }
    }
    if (uploaded.length) {
      update([...urls.value, ...uploaded])
      ElMessage.success('图片上传成功')
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '图片上传失败')
  } finally {
    uploading.value = false
  }
}
</script>

<style scoped>
.uploader {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 8px;
}

.uploader-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.uploader-item {
  position: relative;
  width: 76px;
  height: 76px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  overflow: hidden;
  background: var(--surface-muted);
}

.uploader-item img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.uploader-remove {
  position: absolute;
  top: 2px;
  right: 2px;
  width: 18px;
  height: 18px;
  border: none;
  border-radius: 50%;
  background: rgba(0, 0, 0, 0.55);
  color: var(--color-surface);
  font-size: 13px;
  line-height: 18px;
  padding: 0;
  cursor: pointer;
}

.uploader-trigger {
  width: 76px;
  height: 76px;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-md);
  display: flex;
  align-items: center;
  justify-content: center;
  text-align: center;
  font-size: 12px;
  line-height: 1.3;
  padding: 4px;
  color: var(--color-muted);
  background: var(--surface-subtle);
  cursor: pointer;
  transition: border-color 0.2s, color 0.2s;
}

.uploader-trigger:hover {
  border-color: var(--brand);
  color: var(--brand);
}

.uploader-trigger.disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.uploader-tip {
  width: 100%;
  font-size: 12px;
  line-height: 1.4;
  color: var(--color-muted);
}

.compact .uploader-item,
.compact .uploader-trigger {
  width: 52px;
  height: 52px;
}

.compact .uploader-trigger {
  font-size: 11px;
}
</style>
