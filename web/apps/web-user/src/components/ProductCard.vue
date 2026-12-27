<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { formatMoney } from '@shop/shared'

interface ProductCardItem {
  id: number
  name: string
  subtitle?: string | null
  mainImage?: string | null
  minPrice?: string | number | null
  maxPrice?: string | number | null
  shopName?: string | null
  salesCount?: number | null
}

const props = defineProps<{
  product: ProductCardItem
  seckillPrice?: string | number | null
  couponEligible?: boolean
  actionText?: string
}>()

const emit = defineEmits<{ (e: 'action'): void }>()

const broken = ref(false)
watch(() => props.product.id, () => { broken.value = false })

const isSeckill = computed(() => props.seckillPrice !== null && props.seckillPrice !== undefined)
const salePrice = computed(() => (isSeckill.value ? props.seckillPrice : props.product.minPrice))
const origPrice = computed(() => (isSeckill.value ? props.product.minPrice : null))

function moneyNum(value: string | number | null | undefined) {
  return formatMoney(value).replace(/^¥/, '')
}

const soldText = computed(() => {
  const n = props.product.salesCount ?? 0
  if (n >= 10000) {
    return `${(n / 10000).toFixed(1).replace(/\.0$/, '')}万+`
  }
  return n > 0 ? `${n}件` : ''
})
</script>

<template>
  <router-link :to="`/product/${product.id}`" class="p-card">
    <div class="p-thumb">
      <img
        v-if="product.mainImage && !broken"
        :src="product.mainImage"
        :alt="product.name"
        loading="lazy"
        @error="broken = true"
      >
      <span v-else class="p-fallback">{{ product.name.slice(0, 2) }}</span>
      <span v-if="isSeckill" class="p-badge">秒杀</span>
    </div>
    <div class="p-body">
      <div class="p-tags">
        <span v-if="isSeckill" class="tag tag-red">秒杀</span>
        <span v-if="couponEligible" class="tag tag-orange">券</span>
      </div>
      <div class="p-title">{{ product.name }}</div>
      <div class="p-price">
        <span class="cur">¥</span><strong>{{ moneyNum(salePrice) }}</strong>
        <span v-if="origPrice" class="orig">{{ formatMoney(origPrice) }}</span>
      </div>
      <div class="p-meta">
        <span>{{ soldText ? `已售 ${soldText}` : '' }}</span>
        <span class="shop">{{ product.shopName }}</span>
      </div>
      <div v-if="actionText" class="p-action">
        <button type="button" @click.prevent.stop="emit('action')">{{ actionText }}</button>
      </div>
    </div>
  </router-link>
</template>

<style scoped>
.p-card {
  position: relative;
  display: flex;
  flex-direction: column;
  background: var(--color-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  overflow: hidden;
  transition: box-shadow 0.18s, transform 0.18s;
}

.p-card:hover {
  box-shadow: var(--shadow-card);
  transform: translateY(-2px);
}

.p-thumb {
  position: relative;
  aspect-ratio: 1 / 1;
  overflow: hidden;
  background: var(--surface-muted);
}

.p-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.25s;
}

.p-card:hover .p-thumb img {
  transform: scale(1.03);
}

.p-fallback {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-4);
  font-size: 14px;
  background: var(--surface-muted);
}

.p-badge {
  position: absolute;
  left: 0;
  top: 0;
  padding: 3px 8px;
  border-radius: 0 0 6px 0;
  background: var(--brand);
  color: var(--color-surface);
  font-size: 11px;
  font-weight: 600;
}

.p-body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 8px 10px 10px;
}

.p-tags {
  display: flex;
  gap: 4px;
  min-height: 16px;
  overflow: hidden;
}

.p-title {
  height: 2.8em;
  font-size: var(--font-sm);
  line-height: 1.4;
  color: var(--color-text);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.p-price {
  display: flex;
  align-items: baseline;
  gap: 5px;
  color: var(--brand);
  white-space: nowrap;
}

.p-price .cur {
  font-size: var(--font-xs);
  font-weight: 700;
}

.p-price strong {
  font-size: 19px;
  font-weight: 800;
  line-height: 1.1;
  letter-spacing: -0.3px;
  font-variant-numeric: tabular-nums;
}

.p-price .orig {
  font-size: 11px;
  color: var(--color-muted);
  text-decoration: line-through;
  font-variant-numeric: tabular-nums;
}

.p-meta {
  display: flex;
  justify-content: space-between;
  gap: 6px;
  font-size: 11px;
  color: var(--color-muted);
  white-space: nowrap;
  overflow: hidden;
}

.p-meta .shop {
  overflow: hidden;
  text-overflow: ellipsis;
}

.p-action {
  margin-top: 2px;
}

.p-action button {
  width: 100%;
  height: 28px;
  border: 1px solid var(--brand);
  border-radius: var(--radius-pill);
  background: var(--color-surface);
  color: var(--brand);
  font-size: var(--font-xs);
  cursor: pointer;
}

.p-action button:hover {
  background: var(--brand-light);
}

@media (max-width: 767px) {
  .p-card:hover {
    transform: none;
    box-shadow: none;
  }

  .p-body {
    gap: 4px;
    padding: 6px 7px 8px;
  }

  .p-title {
    font-size: 12.5px;
  }

  .p-price strong {
    font-size: 16px;
  }

  .p-price .orig {
    font-size: 10px;
  }

  .p-meta {
    font-size: 10px;
  }

  .p-tags {
    min-height: 14px;
  }
}
</style>
