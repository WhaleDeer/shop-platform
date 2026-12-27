<template>
  <div class="page-card">
    <el-form :model="form" label-width="100px" style="max-width: 640px">
      <el-form-item label="店铺名称">
        <el-input v-model="form.shopName" />
      </el-form-item>
      <el-form-item label="店铺 Logo">
        <ImageUploader v-model="form.logoUrl" trigger-text="上传 Logo" tip="建议正方形图片，支持 jpg / png / webp，单张不超过 5MB" />
      </el-form-item>
      <el-form-item label="联系人">
        <el-input v-model="form.contactName" />
      </el-form-item>
      <el-form-item label="联系电话">
        <el-input v-model="form.contactPhone" />
      </el-form-item>
      <el-form-item label="店铺简介">
        <el-input v-model="form.description" type="textarea" :rows="3" />
      </el-form-item>
      <el-form-item label="店铺公告">
        <el-input v-model="form.notice" type="textarea" :rows="2" />
      </el-form-item>
      <el-form-item label="营业状态">
        <el-switch v-model="open" active-text="营业中" inactive-text="已打烊" @change="changeOpen" />
      </el-form-item>
      <el-form-item label="商家状态">
        <el-tag :type="form.status === 'APPROVED' ? 'success' : form.status === 'FROZEN' ? 'danger' : 'warning'">
          {{ MERCHANT_STATUS[form.status] ?? form.status }}
        </el-tag>
      </el-form-item>
      <el-form-item label="平台佣金率">
        <span>{{ form.commissionRate }}</span>
      </el-form-item>
      <el-form-item>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </el-form-item>
    </el-form>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, MERCHANT_STATUS } from '@shop/shared'
import { http } from '@/api/http'
import ImageUploader from '@/components/ImageUploader.vue'

interface MerchantProfile {
  shopName: string
  logoUrl: string | null
  description: string | null
  notice: string | null
  contactName: string | null
  contactPhone: string | null
  status: string
  commissionRate: string
  openStatus: string
}

const form = reactive<MerchantProfile>({
  shopName: '',
  logoUrl: '',
  description: '',
  notice: '',
  contactName: '',
  contactPhone: '',
  status: '',
  commissionRate: '',
  openStatus: 'OPEN'
})
const open = ref(true)
const saving = ref(false)

function apply(data: MerchantProfile) {
  Object.assign(form, data)
  open.value = data.openStatus === 'OPEN'
}

onMounted(async () => {
  try {
    apply(await http.get<MerchantProfile>('/merchant/profile'))
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  }
})

async function save() {
  saving.value = true
  try {
    const data = await http.put<MerchantProfile>('/merchant/profile', {
      shopName: form.shopName,
      logoUrl: form.logoUrl,
      description: form.description,
      notice: form.notice,
      contactName: form.contactName,
      contactPhone: form.contactPhone
    })
    apply(data)
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function changeOpen(value: string | number | boolean) {
  try {
    const data = await http.put<MerchantProfile>('/merchant/open-status', { open: Boolean(value) })
    apply(data)
    ElMessage.success(open.value ? '已开始营业' : '已打烊')
  } catch (e) {
    open.value = !open.value
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}
</script>
