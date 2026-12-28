<template>
  <div class="page cart-page">
    <div class="page-head">
      <h2>我的购物车</h2>
      <span v-if="items.length">共 {{ items.length }} 件商品</span>
    </div>

    <div v-loading="loading" class="cart-wrap">
      <el-empty v-if="!loading && !items.length" description="购物车还是空的">
        <el-button type="primary" @click="router.push('/')">去逛逛</el-button>
      </el-empty>

      <template v-if="items.length">
        <div class="cart-head">
          <span></span><span></span><span>商品信息</span><span>单价</span><span>数量</span><span>小计</span><span>操作</span>
        </div>
        <div class="cart-box">
          <div v-for="group in groups" :key="group.merchantId" class="cart-group">
            <div class="cart-shop">
              <router-link :to="`/shop/${group.merchantId}`" class="shop-name">{{ group.shopName }}</router-link>
              <span class="muted">{{ group.items.length }} 件商品</span>
            </div>
            <div v-for="item in group.items" :key="item.id" class="ci" :class="{ invalid: !saleable(item) }">
              <input
                class="chk ci-chk"
                type="checkbox"
                :checked="item.checked && saleable(item)"
                :disabled="!saleable(item)"
                :aria-label="`选择 ${item.spuName}`"
                @change="onToggleChecked(item, $event)"
              >
              <router-link :to="`/product/${item.spuId}`" class="ci-img">
                <img v-if="item.skuImage" :src="item.skuImage" :alt="item.spuName">
                <span v-else>{{ item.spuName.slice(0, 2) }}</span>
              </router-link>
              <div class="ci-info">
                <router-link :to="`/product/${item.spuId}`" class="ci-name">{{ item.spuName }}</router-link>
                <div class="ci-spec">{{ item.skuName }} · {{ item.shopName }}</div>
                <div v-if="!saleable(item)" class="ci-invalid">商品已下架、类目停用或库存不足</div>
                <div class="ci-mprice">{{ formatMoney(item.price) }}</div>
              </div>
              <div class="ci-price">{{ formatMoney(item.price) }}</div>
              <div class="ci-qty">
                <QuantityStepper
                  :model-value="item.quantity"
                  :min="1"
                  :max="Math.max(1, item.availableStock)"
                  @update:model-value="changeQty(item, $event)"
                />
              </div>
              <div class="ci-sub">{{ formatMoney(Number(item.price) * item.quantity) }}</div>
              <button type="button" class="ci-del" @click="remove(item)">删除</button>
            </div>
          </div>
        </div>

        <div class="cart-bar">
          <label class="all">
            <input
              class="chk"
              type="checkbox"
              :checked="allChecked"
              :disabled="!saleableItems.length"
              @change="toggleAll"
            >
            全选
          </label>
          <div class="cb-right">
            <span class="disc">已选 {{ checkedQuantity }} 件</span>
            <span class="sum">合计 <span class="total">{{ formatMoney(totalAmount) }}</span></span>
            <el-button type="primary" :disabled="!checkedItems.length" @click="router.push('/checkout')">
              去结算({{ checkedQuantity }})
            </el-button>
          </div>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, formatMoney, type CartItem } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { useCartStore } from '@/stores/cart'
import QuantityStepper from '@/components/QuantityStepper.vue'

const router = useRouter()
const auth = useAuthStore()
const cart = useCartStore()
const items = computed(() => cart.items)
const loading = ref(false)

function saleable(item: CartItem) {
  return item.spuStatus === 'ON_SALE' && item.skuStatus === 'ENABLE' && item.merchantStatus === 'APPROVED'
    && item.openStatus === 'OPEN' && item.categoryStatus === 'ENABLE'
    && (!item.parentCategoryStatus || item.parentCategoryStatus === 'ENABLE') && item.availableStock >= item.quantity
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

const saleableItems = computed(() => items.value.filter((i) => saleable(i)))
const checkedItems = computed(() => items.value.filter((i) => i.checked && saleable(i)))
const allChecked = computed(() => saleableItems.value.length > 0 && saleableItems.value.every((i) => i.checked))
const checkedQuantity = computed(() => checkedItems.value.reduce((sum, i) => sum + i.quantity, 0))
const totalAmount = computed(() => checkedItems.value.reduce((sum, i) => sum + Number(i.price) * i.quantity, 0).toFixed(2))

async function load() {
  loading.value = true
  try {
    await cart.load(true)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function toggleChecked(item: CartItem, value: string | number | boolean) {
  const checked = Boolean(value)
  try {
    await http.put(`/cart/items/${item.id}`, { checked })
    cart.updateItem(item.id, { checked })
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function onToggleChecked(item: CartItem, event: Event) {
  await toggleChecked(item, (event.target as HTMLInputElement).checked)
}

async function toggleAll(event: Event) {
  const checked = (event.target as HTMLInputElement).checked
  const list = saleableItems.value
  if (!list.length) {
    return
  }
  try {
    await Promise.all(list.map((item) => http.put(`/cart/items/${item.id}`, { checked })))
    list.forEach((item) => cart.updateItem(item.id, { checked }))
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
    await load()
  }
}

async function changeQty(item: CartItem, value: number | undefined) {
  if (!value) {
    return
  }
  try {
    await http.put(`/cart/items/${item.id}`, { quantity: value })
    cart.updateItem(item.id, { quantity: value })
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
    cart.removeItem(item.id)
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
.cart-wrap {
  min-height: 160px;
}

.cart-head {
  display: grid;
  grid-template-columns: 28px 76px 1fr 110px 120px 110px 50px;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border: 1px solid var(--color-border);
  border-bottom: 0;
  border-radius: var(--radius-md) var(--radius-md) 0 0;
  background: var(--surface);
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.cart-box {
  border: 1px solid var(--color-border);
  border-radius: 0 0 var(--radius-md) var(--radius-md);
  background: var(--surface);
  overflow: hidden;
}

.cart-group {
  padding: 0 12px;
  border-bottom: 1px solid var(--color-border);
}

.cart-group:last-child {
  border-bottom: 0;
}

.cart-shop {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 0 4px;
  font-size: var(--font-sm);
}

.shop-name {
  font-weight: 600;
}

.shop-name:hover {
  color: var(--brand);
}

.ci {
  display: grid;
  grid-template-columns: 28px 76px 1fr 110px 120px 110px 50px;
  align-items: center;
  gap: 10px;
  padding: 10px 0;
  border-top: 1px dashed var(--color-border);
  font-size: var(--font-sm);
}

.cart-shop + .ci {
  border-top: 0;
}

.ci.invalid .ci-img,
.ci.invalid .ci-info {
  opacity: 0.55;
}

.ci-img {
  width: 76px;
  height: 76px;
  border: 1px solid var(--color-border);
  border-radius: 4px;
  overflow: hidden;
  background: var(--surface-muted);
  color: var(--text-4);
  font-size: var(--font-xs);
  display: flex;
  align-items: center;
  justify-content: center;
}

.ci-img img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.ci-info {
  min-width: 0;
}

.ci-name {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: var(--font-sm);
  line-height: 1.4;
}

.ci-name:hover {
  color: var(--brand);
}

.ci-spec {
  margin-top: 4px;
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.ci-invalid {
  margin-top: 3px;
  font-size: 11px;
  color: var(--color-error);
}

.ci-mprice {
  display: none;
  margin-top: 4px;
  color: var(--brand);
  font-size: var(--font-md);
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.ci-price {
  font-size: var(--font-sm);
  color: var(--color-text);
  font-variant-numeric: tabular-nums;
}

.ci-qty .stepper {
  height: 28px;
}

.ci-sub {
  font-size: var(--font-md);
  font-weight: 700;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}

.ci-del {
  border: 0;
  padding: 0;
  background: transparent;
  color: var(--color-muted);
  font-size: var(--font-xs);
  text-align: right;
  cursor: pointer;
}

.ci-del:hover {
  color: var(--brand);
}

.cart-bar {
  position: sticky;
  bottom: 12px;
  z-index: 45;
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 12px;
  padding: 9px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  box-shadow: var(--shadow-bar);
  font-size: var(--font-sm);
}

.cart-bar .all {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  white-space: nowrap;
}

.cart-bar .cb-right {
  margin-left: auto;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 14px;
}

.cart-bar .disc {
  font-size: var(--font-xs);
  color: var(--color-muted);
  white-space: nowrap;
}

.cart-bar .sum {
  display: inline-flex;
  align-items: baseline;
  gap: 5px;
  color: var(--text-2);
  font-size: var(--font-xs);
  white-space: nowrap;
}

.cart-bar .total {
  font-size: 20px;
  font-weight: 800;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}

@media (max-width: 767px) {
  .cart-head {
    display: none;
  }

  .cart-box {
    border: 0;
    border-radius: 0;
    background: transparent;
    overflow: visible;
  }

  .cart-group {
    margin-bottom: 8px;
    padding: 0 10px;
    border: 1px solid var(--color-border);
    border-radius: var(--radius-md);
    background: var(--surface);
  }

  .cart-group:last-child {
    border-bottom: 1px solid var(--color-border);
  }

  .ci {
    grid-template-columns: 22px 72px minmax(0, 1fr);
    grid-template-areas:
      "chk img info"
      "chk img qty"
      "chk img del";
    align-items: start;
    gap: 3px 8px;
    padding: 9px 0;
    font-size: var(--font-xs);
  }

  .ci > .ci-chk {
    grid-area: chk;
    margin-top: 22px;
  }

  .ci-img {
    grid-area: img;
    width: 72px;
    height: 72px;
  }

  .ci-info {
    grid-area: info;
  }

  .ci-name {
    font-size: var(--font-xs);
  }

  .ci-spec {
    margin-top: 2px;
    font-size: 11px;
  }

  .ci-mprice {
    display: block;
  }

  .ci-price,
  .ci-sub {
    display: none;
  }

  .ci-qty {
    grid-area: qty;
    justify-self: start;
  }

  .ci-qty .stepper {
    height: 26px;
  }

  .ci-del {
    grid-area: del;
    justify-self: end;
    font-size: 11px;
  }

  .cart-bar {
    bottom: var(--tabbar-height);
    margin-top: 8px;
    gap: 6px;
    padding: 7px 10px;
    border-left: 0;
    border-right: 0;
    border-radius: 0;
  }

  .cart-bar .all {
    gap: 4px;
    font-size: 11px;
  }

  .cart-bar .cb-right {
    gap: 8px;
  }

  .cart-bar .sum {
    flex-direction: column;
    align-items: flex-start;
    gap: 0;
    font-size: 10px;
    line-height: 1.25;
  }

  .cart-bar .total {
    font-size: 16px;
  }

  .cart-bar .disc {
    font-size: 10px;
  }

  .cart-bar :deep(.el-button) {
    height: 34px;
    padding: 0 14px;
    font-size: 12.5px;
  }
}
</style>
