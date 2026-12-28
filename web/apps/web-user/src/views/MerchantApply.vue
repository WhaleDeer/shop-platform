<template>
  <div class="page apply-page" v-loading="loading">
    <div class="page-head">
      <h2>商家入驻</h2>
      <span>提交资料，审核通过后即可使用商家后台</span>
    </div>

    <template v-if="apply">
      <div class="card section apply-hero">
        <div class="apply-hero-top">
          <div>
            <div class="apply-title">{{ apply.shopName }}</div>
            <div class="muted apply-sub">申请编号 #{{ apply.id }}<template v-if="apply.createdAt"> · {{ formatTime(apply.createdAt) }}</template></div>
          </div>
          <el-tag
            size="large"
            :type="apply.status === 'APPROVED' ? 'success' : apply.status === 'PENDING' ? 'warning' : apply.status === 'REJECTED' ? 'danger' : 'info'"
          >
            {{ MERCHANT_STATUS[apply.status] ?? apply.status }}
          </el-tag>
        </div>

        <el-steps v-if="apply.status !== 'REJECTED' && apply.status !== 'FROZEN'" :active="applyStep" finish-status="success" align-center class="apply-steps">
          <el-step title="提交资料" />
          <el-step title="平台审核" />
          <el-step title="开通店铺" />
        </el-steps>

        <el-alert
          v-if="apply.status === 'PENDING'"
          type="info"
          :closable="false"
          show-icon
          title="资料已提交，平台将尽快审核，请耐心等待"
        />
        <el-alert
          v-else-if="apply.status === 'REJECTED'"
          type="error"
          :closable="false"
          show-icon
          :title="`申请未通过：${apply.rejectReason || '请联系平台了解原因并修改资料后重新提交'}`"
        />
        <el-alert
          v-else-if="apply.status === 'FROZEN'"
          type="warning"
          :closable="false"
          show-icon
          title="店铺已被冻结，请联系平台管理员处理"
        />
        <el-alert
          v-else-if="apply.status === 'APPROVED'"
          type="success"
          :closable="false"
          show-icon
          title="审核已通过，可进入商家后台开始经营"
        />
      </div>

      <div class="card section">
        <div class="section-title">申请资料</div>
        <div class="info-row"><span class="muted">店铺名称</span><span>{{ apply.shopName }}</span></div>
        <div class="info-row"><span class="muted">联系人</span><span>{{ apply.contactName }} · {{ apply.contactPhone }}</span></div>
        <div class="info-row"><span class="muted">平台佣金率</span><span>{{ apply.commissionRate }}</span></div>
        <div v-if="apply.description" class="info-row"><span class="muted">店铺简介</span><span>{{ apply.description }}</span></div>
        <div v-if="apply.rejectReason" class="info-row">
          <span class="muted">拒绝原因</span><span class="reject-text">{{ apply.rejectReason }}</span>
        </div>
        <div v-if="apply.status === 'REJECTED'" style="margin-top: 12px">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="请根据拒绝原因修改资料后重新提交审核"
            style="margin-bottom: 12px"
          />
          <el-form :model="form" label-position="top">
            <el-form-item label="店铺名称" required>
              <el-input v-model="form.shopName" maxlength="30" show-word-limit placeholder="将展示在商品与订单中" />
            </el-form-item>
            <div class="form-grid">
              <el-form-item label="联系人" required>
                <el-input v-model="form.contactName" maxlength="20" placeholder="负责人姓名" />
              </el-form-item>
              <el-form-item label="联系电话" required>
                <el-input v-model="form.contactPhone" maxlength="20" placeholder="手机号或座机" />
              </el-form-item>
            </div>
            <el-form-item label="营业执照">
              <ImageUploader v-model="form.businessLicenseUrl" trigger-text="上传执照" tip="选填，支持 jpg / png / webp，单张不超过 5MB" />
            </el-form-item>
            <el-form-item label="店铺简介">
              <el-input v-model="form.description" type="textarea" :rows="3" placeholder="介绍一下你的店铺与主营品类" />
            </el-form-item>
          </el-form>
        </div>
        <div v-if="apply.businessLicenseUrl" class="info-block">
          <div class="muted">营业执照</div>
          <el-image
            :src="apply.businessLicenseUrl"
            :preview-src-list="[apply.businessLicenseUrl]"
            fit="cover"
            class="license-img"
          />
        </div>
        <div class="apply-actions">
          <el-button v-if="apply.status === 'REJECTED'" type="primary" :loading="retrying" :disabled="retrying" @click="retry">重新提交审核</el-button>
          <el-button v-if="apply.status === 'APPROVED'" type="success" @click="enterAdmin">进入商家后台</el-button>
        </div>
      </div>
    </template>

    <template v-else>
      <div class="card section">
        <div class="section-title">申请成为商家</div>
        <div class="apply-tips">
          <div class="tip-item">
            <strong>准备资料</strong>
            <span>店铺名称、联系人、联系电话，建议同时上传营业执照</span>
          </div>
          <div class="tip-item">
            <strong>审核流程</strong>
            <span>提交后由平台审核，通过后即可登录商家后台管理商品与订单</span>
          </div>
        </div>
        <el-form :model="form" label-position="top" class="apply-form">
          <el-form-item label="店铺名称" required>
            <el-input v-model="form.shopName" maxlength="30" show-word-limit placeholder="将展示在商品与订单中" />
          </el-form-item>
          <div class="form-grid">
            <el-form-item label="联系人" required>
              <el-input v-model="form.contactName" maxlength="20" placeholder="负责人姓名" />
            </el-form-item>
            <el-form-item label="联系电话" required>
              <el-input v-model="form.contactPhone" maxlength="20" placeholder="手机号或座机" />
            </el-form-item>
          </div>
          <el-form-item label="营业执照">
            <ImageUploader v-model="form.businessLicenseUrl" trigger-text="上传执照" tip="选填，支持 jpg / png / webp，单张不超过 5MB" />
          </el-form-item>
          <el-form-item label="店铺简介">
            <el-input v-model="form.description" type="textarea" :rows="3" placeholder="介绍一下你的店铺与主营品类" />
          </el-form-item>
          <el-button type="primary" size="large" :loading="submitting" :disabled="submitting" @click="applySubmit">提交入驻申请</el-button>
        </el-form>
      </div>
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ApiError, MERCHANT_STATUS, formatTime } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import ImageUploader from '@/components/ImageUploader.vue'

interface MerchantApply {
  id: number
  shopName: string
  description: string | null
  contactName: string
  contactPhone: string
  businessLicenseUrl: string | null
  status: string
  rejectReason: string | null
  commissionRate: string
  createdAt?: string
}

const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const submitting = ref(false)
const retrying = ref(false)
const apply = ref<MerchantApply | null>(null)
const form = reactive({ shopName: '', contactName: '', contactPhone: '', businessLicenseUrl: '', description: '' })

const applyStep = computed(() => {
  if (apply.value?.status === 'APPROVED') {
    return 3
  }
  if (apply.value?.status === 'PENDING') {
    return 1
  }
  return 0
})

async function load() {
  loading.value = true
  try {
    apply.value = await http.get<MerchantApply | null>('/user/merchant-applies/mine')
    if (apply.value && apply.value.status === 'REJECTED') {
      form.shopName = apply.value.shopName
      form.contactName = apply.value.contactName
      form.contactPhone = apply.value.contactPhone
      form.businessLicenseUrl = apply.value.businessLicenseUrl ?? ''
      form.description = apply.value.description ?? ''
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

async function applySubmit() {
  if (submitting.value) {
    return
  }
  const shopName = form.shopName.trim()
  const contactName = form.contactName.trim()
  const contactPhone = form.contactPhone.trim()
  if (!shopName || !contactName || !contactPhone) {
    ElMessage.warning('请填写店铺名称、联系人和联系电话')
    return
  }
  if (!/^[0-9+\-]{6,20}$/.test(contactPhone)) {
    ElMessage.warning('请输入正确的联系电话')
    return
  }
  submitting.value = true
  try {
    apply.value = await http.post<MerchantApply>('/user/merchant-applies', {
      shopName,
      contactName,
      contactPhone,
      businessLicenseUrl: form.businessLicenseUrl || undefined,
      description: form.description.trim() || undefined
    })
    ElMessage.success('入驻申请已提交')
    await auth.fetchProfile(true)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '提交失败')
  } finally {
    submitting.value = false
  }
}

async function retry() {
  if (retrying.value) {
    return
  }
  const shopName = form.shopName.trim()
  const contactName = form.contactName.trim()
  const contactPhone = form.contactPhone.trim()
  if (!shopName || !contactName || !contactPhone) {
    ElMessage.warning('请填写店铺名称、联系人和联系电话')
    return
  }
  if (!/^[0-9+\-]{6,20}$/.test(contactPhone)) {
    ElMessage.warning('请输入正确的联系电话')
    return
  }
  retrying.value = true
  try {
    apply.value = await http.post<MerchantApply>('/user/merchant-applies/retry', {
      shopName,
      contactName,
      contactPhone,
      businessLicenseUrl: form.businessLicenseUrl || undefined,
      description: form.description.trim() || undefined
    })
    ElMessage.success('已重新提交审核')
    await auth.fetchProfile(true)
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  } finally {
    retrying.value = false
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
.apply-hero {
  border-top: 2px solid var(--brand);
}

.apply-hero-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 14px;
}

.apply-title {
  font-size: var(--font-lg);
  font-weight: 700;
}

.apply-sub {
  margin-top: 2px;
  font-size: var(--font-xs);
}

.apply-steps {
  padding: 4px 0 14px;
}

.apply-tips {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 14px;
}

.tip-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 12px;
  border-radius: var(--radius-md);
  background: var(--surface-muted);
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.tip-item strong {
  font-size: var(--font-sm);
  color: var(--color-text);
}

.apply-form {
  max-width: 620px;
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.info-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 7px 0;
  border-bottom: 1px solid var(--color-border);
  font-size: var(--font-sm);
}

.info-row:last-of-type {
  border-bottom: none;
}

.info-row > span:last-child {
  text-align: right;
  word-break: break-word;
}

.info-block {
  padding-top: 8px;
}

.license-img {
  width: 120px;
  height: 84px;
  margin-top: 6px;
  border-radius: var(--radius-md);
  border: 1px solid var(--color-border);
  cursor: zoom-in;
}

.reject-text {
  color: var(--color-error);
}

.apply-actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 14px;
}

@media (max-width: 767px) {
  .apply-tips,
  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
