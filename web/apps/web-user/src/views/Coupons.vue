<template>
  <div class="page">
    <div class="page-title">我的优惠券</div>
    <el-tabs v-model="status" @tab-change="load">
      <el-tab-pane v-for="(label, key) in USER_COUPON_STATUS" :key="key" :label="label" :name="key" />
    </el-tabs>
    <div v-loading="loading">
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
          <div class="muted small">{{ c.shopName ?? '平台通用券' }}</div>
          <div class="muted small">有效期至 {{ formatDate(c.expireAt) }}</div>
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
}

const router = useRouter()
const list = ref<UserCoupon[]>([])
const status = ref('UNUSED')
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await http.get<PageResult<UserCoupon>>('/user/coupons/mine', { params: { status: status.value, pageSize: 100 } })
    list.value = data.list
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 8px;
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
}

.name {
  font-weight: 600;
  margin-bottom: 4px;
}

.small {
  font-size: 12px;
}
</style>
