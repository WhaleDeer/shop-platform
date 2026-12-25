<template>
  <div class="page" v-loading="loading">
    <div class="page-title">商家入驻</div>

    <template v-if="apply">
      <div class="card section">
        <div class="row">
          <span class="muted">当前状态</span>
          <el-tag :type="apply.status === 'APPROVED' ? 'success' : apply.status === 'PENDING' ? 'warning' : apply.status === 'REJECTED' ? 'danger' : 'info'">
            {{ MERCHANT_STATUS[apply.status] ?? apply.status }}
          </el-tag>
        </div>
        <div class="row"><span class="muted">店铺名称</span><span>{{ apply.shopName }}</span></div>
        <div class="row"><span class="muted">联系人</span><span>{{ apply.contactName }} {{ apply.contactPhone }}</span></div>
        <div class="row"><span class="muted">佣金率</span><span>{{ apply.commissionRate }}</span></div>
        <div v-if="apply.rejectReason" class="row"><span class="muted">拒绝原因</span><span>{{ apply.rejectReason }}</span></div>

        <div class="actions">
          <el-button v-if="apply.status === 'REJECTED'" type="primary" @click="retry">重新提交审核</el-button>
          <el-button v-if="apply.status === 'APPROVED'" type="success" @click="enterAdmin">进入商家后台</el-button>
        </div>
      </div>
      <div v-if="apply.status === 'PENDING'" class="muted">资料已提交，等待平台审核。</div>
      <div v-if="apply.status === 'FROZEN'" class="muted">店铺已被冻结，请联系平台管理员。</div>
    </template>

    <template v-else>
      <div class="card section">
        <div class="section-title">申请成为商家</div>
        <el-form :model="form" label-position="top">
          <el-form-item label="店铺名称"><el-input v-model="form.shopName" /></el-form-item>
          <el-form-item label="联系人"><el-input v-model="form.contactName" /></el-form-item>
          <el-form-item label="联系电话"><el-input v-model="form.contactPhone" /></el-form-item>
          <el-form-item label="营业执照图片 URL"><el-input v-model="form.businessLicenseUrl" placeholder="选填" /></el-form-item>
          <el-form-item label="店铺简介"><el-input v-model="form.description" type="textarea" :rows="3" /></el-form-item>
          <el-button type="primary" :loading="submitting" @click="applySubmit">提交入驻申请</el-button>
        </el-form>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, MERCHANT_STATUS } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface MerchantApply {
  id: number
  shopName: string
  contactName: string
  contactPhone: string
  status: string
  rejectReason: string | null
  commissionRate: string
}

const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const submitting = ref(false)
const apply = ref<MerchantApply | null>(null)
const form = reactive({ shopName: '', contactName: '', contactPhone: '', businessLicenseUrl: '', description: '' })

async function load() {
  loading.value = true
  try {
    apply.value = await http.get<MerchantApply | null>('/user/merchant-applies/mine')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function applySubmit() {
  if (!form.shopName || !form.contactName || !form.contactPhone) {
    ElMessage.warning('请填写完整信息')
    return
  }
  submitting.value = true
  try {
    apply.value = await http.post<MerchantApply>('/user/merchant-applies', { ...form })
    ElMessage.success('入驻申请已提交')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '提交失败')
  } finally {
    submitting.value = false
  }
}

async function retry() {
  try {
    apply.value = await http.post<MerchantApply>('/user/merchant-applies/retry')
    ElMessage.success('已重新提交审核')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

function enterAdmin() {
  window.location.href = '/admin/'
}

onMounted(async () => {
  await auth.fetchProfile(true)
  await load()
})
</script>

<style scoped>
.page-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 12px;
}

.section {
  margin-bottom: 12px;
}

.section-title {
  font-weight: 600;
  margin-bottom: 10px;
}

.row {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 6px 0;
}

.actions {
  display: flex;
  gap: 8px;
  margin-top: 12px;
  flex-wrap: wrap;
}
</style>
