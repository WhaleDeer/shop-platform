<script setup lang="ts">
import { watch } from 'vue'

const props = withDefaults(defineProps<{ modelValue: number; min?: number; max?: number }>(), {
  min: 1,
  max: 99,
})

const emit = defineEmits<{ (e: 'update:modelValue', value: number): void }>()

watch(() => props.max, (max) => {
  if (props.modelValue > max) {
    emit('update:modelValue', Math.max(props.min, max))
  }
})

function step(dir: number) {
  const next = Math.min(props.max, Math.max(props.min, props.modelValue + dir))
  if (next !== props.modelValue) {
    emit('update:modelValue', next)
  }
}
</script>

<template>
  <div class="stepper">
    <button type="button" :disabled="modelValue <= min" aria-label="减少数量" @click="step(-1)">−</button>
    <span>{{ modelValue }}</span>
    <button type="button" :disabled="modelValue >= max" aria-label="增加数量" @click="step(1)">+</button>
  </div>
</template>

<style scoped>
.stepper {
  display: inline-flex;
  height: 30px;
  border: 1px solid var(--color-border-strong);
  border-radius: var(--radius-sm);
  overflow: hidden;
  background: var(--color-surface);
  vertical-align: middle;
}

.stepper button {
  width: 28px;
  border: 0;
  background: var(--surface-muted);
  color: var(--text-2);
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
}

.stepper button:hover:not(:disabled) {
  color: var(--brand);
}

.stepper button:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.stepper span {
  width: 38px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-left: 1px solid var(--color-border);
  border-right: 1px solid var(--color-border);
  font-size: var(--font-sm);
  font-variant-numeric: tabular-nums;
}

@media (max-width: 767px) {
  .stepper {
    height: 28px;
  }

  .stepper button {
    width: 26px;
  }

  .stepper span {
    width: 34px;
  }
}
</style>
