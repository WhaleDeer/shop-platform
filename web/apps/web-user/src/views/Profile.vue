<template>
  <div class="page" v-loading="loading">
    <div class="page-head"><h2>个人中心</h2><span>账号、地址与安全设置</span></div>
    <div class="card section user-card">
      <div class="avatar">
        <img v-if="auth.profile?.avatarUrl" :src="auth.profile.avatarUrl" alt="头像">
        <template v-else>{{ (auth.profile?.nickname ?? '用').slice(0, 1) }}</template>
      </div>
      <div>
        <div class="nickname">{{ auth.profile?.nickname }}</div>
        <div class="muted">{{ auth.profile?.loginName }}</div>
      </div>
    </div>

    <div class="card section menu-grid">
      <router-link to="/wallet" class="menu-item">我的钱包</router-link>
      <router-link to="/coupons" class="menu-item">我的优惠券</router-link>
      <router-link to="/coupon-center" class="menu-item">领券中心</router-link>
      <router-link to="/favorites" class="menu-item">我的收藏</router-link>
      <router-link to="/orders" class="menu-item">我的订单</router-link>
      <router-link to="/after-sales" class="menu-item">我的售后</router-link>
      <router-link to="/merchant-apply" class="menu-item">商家入驻</router-link>
    </div>

    <div class="card section">
      <div class="section-title">个人资料</div>
      <el-form label-position="top">
        <el-form-item label="昵称"><el-input v-model="profileForm.nickname" /></el-form-item>
        <el-form-item label="头像">
          <ImageUploader v-model="profileForm.avatarUrl" trigger-text="上传头像" tip="建议正方形图片，支持 jpg / png / webp，单张不超过 5MB" />
        </el-form-item>
        <el-button type="primary" size="small" :loading="profileSaving" @click="saveProfile">保存资料</el-button>
      </el-form>
    </div>

    <div class="card section">
      <div class="section-title">修改密码</div>
      <el-form label-position="top">
        <el-form-item label="原密码"><el-input v-model="pwdForm.oldPassword" type="password" show-password /></el-form-item>
        <el-form-item label="新密码"><el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="至少 8 位，含字母和数字" /></el-form-item>
        <el-button type="primary" size="small" @click="changePassword">修改密码</el-button>
      </el-form>
    </div>

    <div class="card section">
      <div class="section-title">收货地址</div>
      <div v-for="a in addresses" :key="a.id" class="address-item">
        <div>
          <div><strong>{{ a.receiver }}</strong> {{ a.phone }} <el-tag v-if="a.isDefault" size="small" type="success">默认</el-tag></div>
          <div class="muted small">{{ a.province }}{{ a.city }}{{ a.district }}{{ a.detail }}</div>
        </div>
        <div class="addr-ops">
          <el-button v-if="!a.isDefault" size="small" @click="setDefault(a)">设为默认</el-button>
          <el-button size="small" type="danger" @click="removeAddress(a)">删除</el-button>
        </div>
      </div>
      <el-empty v-if="!addresses.length" description="暂无收货地址" :image-size="60" />
      <el-button size="small" type="primary" style="margin-top: 8px" @click="addrVisible = true">新增地址</el-button>
    </div>

    <div class="card section">
      <el-button type="danger" plain style="width: 100%" @click="logout">退出登录</el-button>
    </div>

    <el-dialog v-model="addrVisible" title="新增收货地址" width="92%" style="max-width: 440px">
      <el-form :model="addrForm" label-position="top">
        <el-form-item label="收货人"><el-input v-model="addrForm.receiver" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="addrForm.phone" maxlength="11" /></el-form-item>
        <el-form-item label="省 / 市 / 区">
          <div class="region-row">
            <el-input v-model="addrForm.province" placeholder="省" />
            <el-input v-model="addrForm.city" placeholder="市" />
            <el-input v-model="addrForm.district" placeholder="区" />
          </div>
        </el-form-item>
        <el-form-item label="详细地址"><el-input v-model="addrForm.detail" /></el-form-item>
        <el-form-item><el-checkbox v-model="addrForm.isDefault">设为默认地址</el-checkbox></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="addrVisible = false">取消</el-button>
        <el-button type="primary" :loading="addressSaving" @click="createAddress">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, type AddressItem, type Profile } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import ImageUploader from '@/components/ImageUploader.vue'

const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const profileSaving = ref(false)
const addresses = ref<AddressItem[]>([])
const profileForm = reactive({ nickname: '', avatarUrl: '' })
const pwdForm = reactive({ oldPassword: '', newPassword: '' })
const addrVisible = ref(false)
const addressSaving = ref(false)
const addrForm = reactive({ receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: false })

async function loadAddresses() {
  addresses.value = await http.get<AddressItem[]>('/user/addresses')
}

async function saveProfile() {
  if (profileSaving.value) {
    return
  }
  profileSaving.value = true
  try {
    const data = await http.put<Profile>('/auth/me', { nickname: profileForm.nickname, avatarUrl: profileForm.avatarUrl || null })
    auth.profile = data
    profileForm.avatarUrl = data.avatarUrl ?? ''
    ElMessage.success('资料已保存')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    profileSaving.value = false
  }
}

async function changePassword() {
  if (!pwdForm.oldPassword || !pwdForm.newPassword) {
    ElMessage.warning('请填写原密码和新密码')
    return
  }
  try {
    await http.put('/auth/me/password', { ...pwdForm })
    ElMessage.success('密码已修改，请重新登录')
    await auth.logout()
    await router.replace('/login')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '修改失败')
  }
}

async function createAddress() {
  if (!addrForm.receiver.trim() || !addrForm.province.trim() || !addrForm.city.trim()
      || !addrForm.district.trim() || !addrForm.detail.trim()) {
    ElMessage.warning('请填写完整的收货人、省市区和详细地址')
    return
  }
  if (!/^1\d{10}$/.test(addrForm.phone.trim())) {
    ElMessage.warning('请输入正确的 11 位手机号')
    return
  }
  addressSaving.value = true
  try {
    await http.post('/user/addresses', { ...addrForm, phone: addrForm.phone.trim() })
    addrVisible.value = false
    Object.assign(addrForm, { receiver: '', phone: '', province: '', city: '', district: '', detail: '', isDefault: false })
    await loadAddresses()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    addressSaving.value = false
  }
}

async function setDefault(a: AddressItem) {
  try {
    await http.put(`/user/addresses/${a.id}/default`)
    await loadAddresses()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '操作失败')
  }
}

async function removeAddress(a: AddressItem) {
  try {
    await ElMessageBox.confirm('确认删除该地址？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await http.delete(`/user/addresses/${a.id}`)
    await loadAddresses()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '删除失败')
  }
}

async function logout() {
  await auth.logout()
  await router.replace('/login')
}

onMounted(async () => {
  loading.value = true
  try {
    await auth.fetchProfile(true)
    profileForm.nickname = auth.profile?.nickname ?? ''
    profileForm.avatarUrl = auth.profile?.avatarUrl ?? ''
    await loadAddresses()
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.user-card {
  display: flex;
  align-items: center;
  gap: 12px;
  border-top: 2px solid var(--brand);
}

.avatar {
  width: 48px;
  height: 48px;
  border-radius: 50%;
  overflow: hidden;
  background: var(--brand-light);
  border: 1px solid rgba(225, 37, 27, 0.25);
  color: var(--brand);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
  font-weight: 700;
  flex-shrink: 0;
}

.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.nickname {
  font-size: var(--font-lg);
  font-weight: 700;
}

.menu-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(132px, 1fr));
  gap: 8px;
}

.menu-item {
  padding: 12px 8px;
  text-align: center;
  background: var(--surface-subtle);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  font-size: var(--font-sm);
  transition: border-color 0.18s, color 0.18s, background 0.18s;
}

.menu-item:hover {
  border-color: rgba(225, 37, 27, 0.3);
  background: var(--brand-soft);
  color: var(--brand);
}

.address-item {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  padding: 10px 0;
  border-top: 1px dashed var(--color-border);
}

.address-item:first-of-type {
  border-top: none;
  padding-top: 0;
}

.addr-ops {
  display: flex;
  flex-shrink: 0;
  gap: 6px;
  align-items: center;
}

.small {
  font-size: var(--font-xs);
}

.region-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

@media (max-width: 767px) {
  .menu-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .address-item {
    flex-wrap: wrap;
  }
}
</style>
