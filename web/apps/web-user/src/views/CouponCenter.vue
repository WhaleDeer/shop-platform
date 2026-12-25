<template>
  <div class="page">
    <div class="page-title">领券中心</div>
    <div v-loading="loading" class="coupon-list">
      <div v-for="c in list" :key="c.id" class="card coupon">
        <div class="left">
          <div class="amount">
            <template v-if="c.type === 'FIXED'">¥{{ c.discountAmount }}</template>
            <template v-else>{{ Number(c.discountRate) * 10 }}折</template>
          </div>
          <div class="muted small">满{{ c.thresholdAmount }}可用</div>
        </div>
        <div class="right">
          <div class="name">{{ c.name }}</div>
          <div class="muted small">{{ c.shopName ?? '平台通用券' }} · 每人限领 {{ c.perUserLimit }} 张 · 剩余 {{ c.remaining }} 张</div>
          <div class="muted small">有效期至 {{ formatDate(c.endTime) }}</div>
          <el-button size="small" type="primary" :disabled="c.remaining <= 0" @click="claim(c)">立即领取</el-button>
        </div>
      </div>
    </div>
    <el-empty v-if="!loading && !list.length" description="暂无可领取的优惠券" />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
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
  endTime: string
}

const router = useRouter()
const auth = useAuthStore()
const list = ref<ClaimableCoupon[]>([])
const loading = ref(false)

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
</script>

<style scoped>
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 12px;
}

.coupon {
  display: flex;
  gap: 12px;
  margin-bottom: 10px;
}

.left {
  width: 96px;
  text-align: center;
  border-right: 1px dashed var(--color-border);
  padding-right: 10px;
}

.amount {
  font-size: 20px;
  font-weight: 700;
  color: var(--color-price);
}

.right {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
  align-items: flex-start;
}

.name {
  font-weight: 600;
}

.small {
  font-size: 12px;
}
</style>
