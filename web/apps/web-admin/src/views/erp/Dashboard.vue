<template>
  <div class="stat-grid">
    <div class="stat-card">
      <div class="label">当前店铺</div>
      <div class="value" style="font-size: 18px">{{ auth.staff?.merchantName ?? '-' }}</div>
    </div>
    <div class="stat-card">
      <div class="label">部门</div>
      <div class="value" style="font-size: 18px">ERP 仓储</div>
    </div>
    <div class="stat-card">
      <div class="label">角色</div>
      <div class="value" style="font-size: 18px">{{ STAFF_ROLE[auth.staff?.staffRole ?? ''] ?? '-' }}</div>
    </div>
    <div class="stat-card">
      <div class="label">店铺营业状态</div>
      <div class="value" style="font-size: 18px">{{ auth.staff?.openStatus === 'OPEN' ? '营业中' : '已打烊' }}</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { STAFF_ROLE } from '@shop/shared'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
</script>
