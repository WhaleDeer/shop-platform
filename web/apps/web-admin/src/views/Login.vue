<template>
  <div class="login-page">
    <div class="login-box">
      <div class="guide">
        <div class="page-brand">鲸鹿商城 · 管理后台</div>
        <div class="page-sub">三个入口共用一套后台，按账号自动进入对应工作台，菜单与权限互不可见</div>
        <div class="portal-list">
          <div class="portal-item admin">
            <div class="portal-head">
              <span class="portal-name">平台运营端</span>
              <span class="portal-who">平台管理员（admin）</span>
            </div>
            <div class="portal-desc">
              全平台视角：商家入驻与佣金、类目与平台券、秒杀审核、平台订单、结算/提现审核、对账与模拟交易、操作日志与平台配置
            </div>
          </div>
          <div class="portal-item merchant">
            <div class="portal-head">
              <span class="portal-name">商家中心</span>
              <span class="portal-who">店主 / 运营（merchant1、merchant2、merchant3、mer_ops）</span>
            </div>
            <div class="portal-desc">
              只管本店铺：店铺资料、商品与库存价格、优惠券/满减/秒杀、订单发货进度、售后与评价；店主额外可见员工管理、结算提现与商家钱包账本
            </div>
          </div>
          <div class="portal-item erp">
            <div class="portal-head">
              <span class="portal-name">ERP 仓储端</span>
              <span class="portal-who">仓库管理员 / 采购员 / 财务（erp_wh、erp_buy、erp_fin、erp_wh3）</span>
            </div>
            <div class="portal-desc">
              只管本店铺货物流：库存与出入库流水、盘点、采购与供应商、仓库、订单发货；财务专员额外可见商家结算、提现与报表
            </div>
          </div>
        </div>
        <div v-if="isDev" class="demo-tip">演示密码：admin Admin@123456 ｜ merchant1~3 Merchant@123456 ｜ erp_*/mer_ops Staff@123456</div>
      </div>

      <el-card class="login-card">
        <template #header>
          <div class="login-title">登录管理后台</div>
        </template>
        <el-form :model="form" label-position="top" @submit.prevent="submit">
          <el-form-item label="账号">
            <el-input v-model="form.loginName" placeholder="登录名" autocomplete="username" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" type="password" placeholder="密码" show-password autocomplete="current-password" @keyup.enter="submit" />
          </el-form-item>
          <el-button type="primary" :loading="loading" style="width: 100%" @click="submit">登录</el-button>
          <div class="hint">登录后按角色自动进入平台运营端 / 商家中心 / ERP 仓储端</div>
        </el-form>
      </el-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError } from '@shop/shared'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const isDev = import.meta.env.DEV
const form = reactive({ loginName: '', password: '' })

async function submit() {
  if (!form.loginName || !form.password) {
    ElMessage.warning('请输入账号和密码')
    return
  }
  loading.value = true
  try {
    await auth.login(form.loginName.trim(), form.password)
    if (!auth.role) {
      ElMessage.error('该账号没有后台访问权限')
      await auth.logout()
      return
    }
    await router.replace(auth.homePath)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '登录失败')
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  background: linear-gradient(135deg, #e0e7ff, #f5f7fb);
}

.login-box {
  width: 100%;
  max-width: 920px;
  display: grid;
  grid-template-columns: 1fr;
  gap: 20px;
  align-items: stretch;
}

@media (min-width: 860px) {
  .login-box {
    grid-template-columns: minmax(0, 1fr) 360px;
  }
}

.guide {
  background: #fff;
  border: 1px solid var(--color-border);
  border-radius: 10px;
  padding: 22px;
}

.page-brand {
  font-size: 22px;
  font-weight: 700;
  color: #1e293b;
}

.page-sub {
  margin-top: 6px;
  font-size: 13px;
  color: var(--color-muted);
}

.portal-list {
  margin-top: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.portal-item {
  border-radius: 8px;
  padding: 12px 14px;
  border-left: 4px solid #64748b;
  background: #f8fafc;
}

.portal-item.admin {
  border-left-color: #4338ca;
  background: #eef2ff;
}

.portal-item.merchant {
  border-left-color: #047857;
  background: #ecfdf5;
}

.portal-item.erp {
  border-left-color: #0369a1;
  background: #e0f2fe;
}

.portal-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.portal-name {
  font-weight: 700;
  font-size: 14px;
}

.portal-who {
  font-size: 12px;
  color: var(--color-muted);
}

.portal-desc {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: #475569;
}

.demo-tip {
  margin-top: 14px;
  padding: 8px 10px;
  border-radius: 6px;
  background: #fef3c7;
  color: #92400e;
  font-size: 12px;
  line-height: 1.6;
}

.login-card {
  width: 100%;
}

.login-title {
  font-size: 18px;
  font-weight: 600;
  text-align: center;
}

.hint {
  margin-top: 10px;
  font-size: 12px;
  color: var(--color-muted);
  text-align: center;
}
</style>
