<template>
  <div class="page">
    <div class="page-head"><h2>领券中心</h2><span>先领券，下单更划算</span></div>

    <div v-loading="loading" class="coupon-list">
      <div v-for="c in list" :key="c.id" class="coupon-card">
        <div class="coupon-amt">
          <strong v-if="c.type === 'FIXED'"><small>¥</small>{{ Number(c.discountAmount ?? 0) }}</strong>
          <strong v-else>{{ Number(c.discountRate) * 10 }}折</strong>
          <span>满{{ Number(c.thresholdAmount) }}可用</span>
        </div>
        <div class="coupon-info">
          <strong>{{ c.name }}</strong>
          <span>{{ c.shopName ?? '平台通用券' }} · 每人限领 {{ c.perUserLimit }} 张 · 剩余 {{ c.remaining }} 张</span>
          <span>有效期至 {{ formatDate(c.endTime) }}</span>
        </div>
        <div class="coupon-op">
          <el-button type="primary" size="small" :disabled="isClaimed(c) || c.remaining <= 0" @click="claim(c)">
            {{ isClaimed(c) ? '已领取' : c.remaining > 0 ? '立即领取' : '已抢光' }}
          </el-button>
        </div>
      </div>
    </div>

    <el-empty v-if="!loading && !list.length" description="暂无可领取的优惠券" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, formatDate } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface ClaimableCoupon {
  id: number
  name: string
  type: string
  thresholdAmount: string
  discountAmount: string | null
  discountRate: string | null
  shopName: string | null
  perUserLimit: number
  remaining: number
  claimedCount: number
  endTime: string
}

const router = useRouter()
const auth = useAuthStore()
const list = ref<ClaimableCoupon[]>([])
const loading = ref(false)

function isClaimed(c: ClaimableCoupon) {
  return c.claimedCount >= 1
}

async function load() {
  loading.value = true
  try {
    list.value = await http.get<ClaimableCoupon[]>('/coupons/claimable')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function claim(c: ClaimableCoupon) {
  if (!auth.isLogin) {
    await router.push({ path: '/login', query: { redirect: '/coupon-center' } })
    return
  }
  try {
    await http.post(`/user/coupons/${c.id}/claim`)
    ElMessage.success('领取成功')
    await load()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '领取失败')
  }
}

onMounted(load)
watch(() => auth.isLogin, () => {
  load()
})
</script>

<style scoped>
.coupon-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  min-height: 100px;
  align-content: start;
}

.coupon-card {
  display: flex;
  align-items: stretch;
  min-height: 88px;
  border: 1px solid rgba(225, 37, 27, 0.18);
  border-radius: var(--radius-md);
  overflow: hidden;
  background: linear-gradient(90deg, var(--brand-soft), var(--surface));
}

.coupon-amt {
  width: 88px;
  flex-shrink: 0;
  padding: 8px;
  border-right: 1px dashed rgba(225, 37, 27, 0.25);
  background: var(--brand-light);
  color: var(--brand);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}

.coupon-amt strong {
  font-size: 23px;
  font-weight: 800;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.coupon-amt strong small {
  margin-right: 1px;
  font-size: 12px;
}

.coupon-amt span {
  margin-top: 4px;
  font-size: 10.5px;
  color: var(--gold);
  white-space: nowrap;
}

.coupon-info {
  flex: 1;
  min-width: 0;
  padding: 10px 8px 10px 12px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 3px;
}

.coupon-info strong {
  font-size: var(--font-sm);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.coupon-info span {
  font-size: var(--font-xs);
  color: var(--color-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.coupon-op {
  display: flex;
  align-items: center;
  padding: 0 10px 0 4px;
}

@media (max-width: 767px) {
  .coupon-list {
    grid-template-columns: 1fr;
    gap: 8px;
  }

  .coupon-card {
    min-height: 76px;
  }

  .coupon-amt {
    width: 72px;
  }

  .coupon-amt strong {
    font-size: 19px;
  }

  .coupon-info {
    padding: 8px 6px 8px 10px;
  }

  .coupon-op {
    padding: 0 8px 0 2px;
  }
}
</style>
