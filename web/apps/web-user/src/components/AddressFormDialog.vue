<template>
  <el-dialog
    :model-value="modelValue"
    :title="editing ? '编辑收货地址' : '新增收货地址'"
    width="92%"
    style="max-width: 460px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-form :model="form" label-position="top">
      <el-form-item label="收货人">
        <el-input v-model="form.receiver" placeholder="收货人姓名" />
      </el-form-item>
      <el-form-item label="手机号">
        <el-input v-model="form.phone" maxlength="11" placeholder="11 位手机号" />
      </el-form-item>
      <el-form-item label="省 / 市 / 区">
        <div class="region-row">
          <el-input v-model="form.province" placeholder="省" />
          <el-input v-model="form.city" placeholder="市" />
          <el-input v-model="form.district" placeholder="区" />
        </div>
      </el-form-item>
      <el-form-item label="详细地址">
        <el-input v-model="form.detail" placeholder="街道、门牌号等" />
      </el-form-item>
      <el-form-item>
        <el-checkbox v-model="form.isDefault">设为默认地址</el-checkbox>
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ApiError, type AddressItem } from '@shop/shared'
import { http } from '@/api/http'

const props = defineProps<{ modelValue: boolean; editing?: AddressItem | null }>()
const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'created', value: AddressItem): void
}>()

const saving = ref(false)
const form = reactive({
  receiver: '',
  phone: '',
  province: '',
  city: '',
  district: '',
  detail: '',
  isDefault: false
})

function reset() {
  Object.assign(form, { receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: false })
}

watch(() => props.modelValue, (open) => {
  if (!open) {
    return
  }
  if (props.editing) {
    Object.assign(form, {
      receiver: props.editing.receiver,
      phone: props.editing.phone,
      province: props.editing.province,
      city: props.editing.city,
      district: props.editing.district,
      detail: props.editing.detail,
      isDefault: props.editing.isDefault
    })
  } else {
    reset()
  }
})

async function submit() {
  if (saving.value) {
    return
  }
  const receiver = form.receiver.trim()
  const phone = form.phone.trim()
  const province = form.province.trim()
  const city = form.city.trim()
  const district = form.district.trim()
  const detail = form.detail.trim()
  if (!receiver || !province || !city || !district || !detail) {
    ElMessage.warning('请填写完整的收货人、省市区和详细地址')
    return
  }
  if (!/^1\d{10}$/.test(phone)) {
    ElMessage.warning('请输入正确的 11 位手机号')
    return
  }
  saving.value = true
  try {
    const payload = { receiver, phone, province, city, district, detail, isDefault: form.isDefault }
    const saved = props.editing
      ? await http.put<AddressItem>(`/user/addresses/${props.editing.id}`, payload)
      : await http.post<AddressItem>('/user/addresses', payload)
    ElMessage.success('收货地址已保存')
    emit('created', saved)
    emit('update:modelValue', false)
    reset()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.region-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
</style>
