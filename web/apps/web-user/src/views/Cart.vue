<template>
  <div class="page">
    <div class="page-title">购物车</div>
    <el-empty v-if="!loading && !items.length" description="购物车还是空的">
      <el-button type="primary" @click="router.push('/')">去逛逛</el-button>
    </el-empty>
    <div v-loading="loading">
      <div v-for="group in groups" :key="group.merchantId" class="card group">
        <div class="group-title">{{ group.shopName }}</div>
        <div v-for="item in group.items" :key="item.id" class="cart-item">
          <el-checkbox :model-value="item.checked" :disabled="!saleable(item)" @change="toggleChecked(item, $event)" />
          <div class="thumb" @click="router.push(`/product/${item.spuId}`)">
            <img v-if="item.skuImage" :src="item.skuImage" :alt="item.spuName" />
            <span v-else>{{ item.spuName.slice(0, 4) }}</span>
          </div>
          <div class="item-info">
            <div class="name ellipsis" @click="router.push(`/product/${item.spuId}`)">{{ item.spuName }}</div>
            <div class="muted">{{ item.skuName }}</div>
            <div v-if="!saleable(item)" class="invalid">商品已下架或库存不足</div>
            <div class="price">¥{{ item.price }}</div>
          </div>
          <div class="item-ops">
            <el-input-number :model-value="item.quantity" :min="1" :max="Math.max(1, item.availableStock)" size="small" @change="changeQty(item, $event)" />
            <el-button link type="danger" size="small" @click="remove(item)">删除</el-button>
          </div>
        </div>
      </div>
    </div>

    <div v-if="items.length" class="checkout-bar card">
      <div class="total">
        已选 <strong>{{ checkedItems.length }}</strong> 件，合计 <span class="price">¥{{ totalAmount }}</span>
      </div>
      <el-button type="primary" :disabled="!checkedItems.length" @click="router.push('/checkout')">去结算</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, type CartItem } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()
const items = ref<CartItem[]>([])
const loading = ref(false)

function saleable(item: CartItem) {
  return item.spuStatus === 'ON_SALE' && item.skuStatus === 'ENABLE' && item.merchantStatus === 'APPROVED'
    && item.openStatus === 'OPEN' && item.availableStock >= item.quantity
}

const groups = computed(() => {
  const map = new Map<number, { merchantId: number; shopName: string; items: CartItem[] }>()
  for (const item of items.value) {
    if (!map.has(item.merchantId)) {
      map.set(item.merchantId, { merchantId: item.merchantId, shopName: item.shopName, items: [] })
    }
    map.get(item.merchantId)?.items.push(item)
  }
  return [...map.values()]
})

const checkedItems = computed(() => items.value.filter((i) => i.checked && saleable(i)))
const totalAmount = computed(() => checkedItems.value.reduce((sum, i) => sum + Number(i.price) * i.quantity, 0).toFixed(2))

async function load() {
  loading.value = true
  try {
    items.value = await http.get<CartItem[]>('/cart')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function toggleChecked(item: CartItem, value: string | number | boolean) {
  try {
    await http.put(`/cart/items/${item.id}`, { checked: Boolean(value) })
    item.checked = Boolean(value)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function changeQty(item: CartItem, value: number | undefined) {
  if (!value) {
    return
  }
  try {
    await http.put(`/cart/items/${item.id}`, { quantity: value })
    item.quantity = value
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
    await load()
  }
}

async function remove(item: CartItem) {
  try {
    await ElMessageBox.confirm('确认删除该商品？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.delete(`/cart/items/${item.id}`)
    items.value = items.value.filter((i) => i.id !== item.id)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '删除失败')
  }
}

onMounted(async () => {
  if (!auth.isLogin) {
    await router.replace({ path: '/login', query: { redirect: '/cart' } })
    return
  }
  await load()
})
</script>

<style scoped>
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 12px;
}

.group {
  margin-bottom: 12px;
}

.group-title {
  font-weight: 600;
  margin-bottom: 8px;
}

.cart-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
  border-top: 1px solid var(--color-border);
}

.thumb {
  width: 56px;
  height: 56px;
  border-radius: 6px;
  background: #eef2ff;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  font-size: 12px;
  color: #64748b;
  flex-shrink: 0;
}

.thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.item-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.invalid {
  color: var(--color-error);
  font-size: 12px;
}

.item-ops {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4px;
}

.checkout-bar {
  position: sticky;
  bottom: 60px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-top: 8px;
}

@media (min-width: 768px) {
  .checkout-bar {
    bottom: 0;
  }
}
</style>
