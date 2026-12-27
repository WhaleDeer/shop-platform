<template>
  <div class="page">
    <div class="page-head"><h2>我的优惠券</h2><span v-if="list.length">共 {{ list.length }} 张</span></div>

    <el-tabs v-model="status" class="coupon-tabs" @tab-change="load">
      <el-tab-pane v-for="(label, key) in USER_COUPON_STATUS" :key="key" :label="label" :name="key" />
    </el-tabs>

    <div v-loading="loading" class="coupon-list">
      <div v-for="c in list" :key="c.id" class="coupon-card">
        <div class="coupon-amt">
          <strong v-if="c.type === 'FIXED'"><small>¥</small>{{ Number(c.discountAmount ?? 0) }}</strong>
          <strong v-else>{{ Number(c.discountRate) * 10 }}折</strong>
          <span>满{{ Number(c.thresholdAmount) }}可用</span>
        </div>
        <div class="coupon-info">
          <strong>{{ c.name }}</strong>
          <span>{{ c.shopName ?? '平台通用券' }}</span>
          <span>有效期至 {{ formatDate(c.expireAt) }}</span>
        </div>
      </div>
    </div>

    <el-empty v-if="!loading && !list.length" description="暂无优惠券">
      <el-button type="primary" @click="router.push('/coupon-center')">去领券中心</el-button>
    </el-empty>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, USER_COUPON_STATUS, formatDate, type PageResult } from '@shop/shared'
import { http } from '@/api/http'

interface UserCoupon {
  id: number
  couponId: number
  name: string
  type: string
  thresholdAmount: string
  discountAmount: string | null
  discountRate: string | null
  shopName: string | null
  expireAt: string
  couponStatus?: string
}

const router = useRouter()
const list = ref<UserCoupon[]>([])
const status = ref('UNUSED')
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<UserCoupon>>('/user/coupons/mine', { params: { status: status.value, pageSize: 100 } })
    const now = Date.now()
    list.value = status.value === 'UNUSED'
      ? data.list.filter((c) => new Date(c.expireAt).getTime() > now && (!c.couponStatus || c.couponStatus === 'ACTIVE'))
      : data.list
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.coupon-tabs :deep(.el-tabs__header) {
  margin: 0 0 10px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
  overflow: hidden;
}

.coupon-tabs :deep(.el-tabs__nav-wrap) {
  padding: 0 8px;
}

.coupon-tabs :deep(.el-tabs__nav-wrap::after) {
  display: none;
}

.coupon-tabs :deep(.el-tabs__item) {
  height: 40px;
  font-size: var(--font-sm);
}

.coupon-tabs :deep(.el-tabs__active-bar) {
  height: 2px;
  border-radius: 2px;
  background: var(--brand);
}

.coupon-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  min-height: 100px;
}

.coupon-card {
  display: flex;
  align-items: stretch;
  min-height: 84px;
  border: 1px solid rgba(225, 37, 27, 0.18);
  border-radius: var(--radius-md);
  overflow: hidden;
  background: linear-gradient(90deg, var(--brand-soft), var(--surface));
}

.coupon-amt {
  width: 92px;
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
  padding: 10px 12px;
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

@media (max-width: 767px) {
  .coupon-list {
    grid-template-columns: 1fr;
    gap: 8px;
  }

  .coupon-card {
    min-height: 72px;
  }

  .coupon-amt {
    width: 76px;
  }

  .coupon-amt strong {
    font-size: 19px;
  }
}
</style>
