<template>
  <div class="page profile-page" v-loading="loading">
    <div class="page-head"><h2>个人中心</h2><span>账户、订单与地址管理</span></div>

    <div class="profile-layout">
      <aside class="account-nav">
        <router-link
          v-for="item in navItems"
          :key="item.label"
          :to="item.to"
          class="nav-item"
          :class="{ active: activeNav === item.label }"
          @click="onNavClick(item)"
        >
          {{ item.label }}
        </router-link>
      </aside>

      <div class="profile-main">
        <section class="card section user-card">
          <div class="avatar">
            <img v-if="auth.profile?.avatarUrl" :src="auth.profile.avatarUrl" alt="头像">
            <template v-else>{{ (auth.profile?.nickname ?? '用').slice(0, 1) }}</template>
          </div>
          <div class="user-meta">
            <div class="nickname">{{ auth.profile?.nickname }}</div>
            <div class="muted">{{ auth.profile?.loginName }}</div>
          </div>
          <el-button class="user-logout" size="small" @click="logout">退出登录</el-button>
        </section>

        <section class="card section">
          <div class="section-title">我的订单</div>
          <div class="order-shortcuts">
            <router-link
              v-for="s in orderShortcuts"
              :key="s.status"
              :to="{ path: '/orders', query: { status: s.status } }"
              class="shortcut"
            >
              <strong>{{ orderCounts[s.status] ?? 0 }}</strong>
              <span>{{ s.label }}</span>
            </router-link>
          </div>
        </section>

        <section class="card section">
          <div class="section-title">我的资产</div>
          <div class="asset-grid">
            <router-link to="/wallet" class="asset-card">
              <span class="asset-label">钱包余额</span>
              <strong>¥{{ walletBalance }}</strong>
            </router-link>
            <router-link to="/coupons" class="asset-card">
              <span class="asset-label">可用优惠券</span>
              <strong>{{ couponCount }} 张</strong>
            </router-link>
            <router-link to="/favorites" class="asset-card">
              <span class="asset-label">我的收藏</span>
              <strong>{{ favoriteCount }} 件</strong>
            </router-link>
          </div>
        </section>

        <section id="address" class="card section">
          <div class="section-title">收货地址</div>
          <div v-for="a in addresses" :key="a.id" class="address-item">
            <div>
              <div><strong>{{ a.receiver }}</strong> {{ a.phone }} <el-tag v-if="a.isDefault" size="small" type="success">默认</el-tag></div>
              <div class="muted small">{{ a.province }}{{ a.city }}{{ a.district }}{{ a.detail }}</div>
            </div>
            <div class="addr-ops">
              <el-button v-if="!a.isDefault" size="small" @click="setDefault(a)">设为默认</el-button>
              <el-button size="small" @click="openEditAddress(a)">编辑</el-button>
              <el-button size="small" type="danger" @click="removeAddress(a)">删除</el-button>
            </div>
          </div>
          <el-empty v-if="!addresses.length" description="暂无收货地址" :image-size="60" />
          <el-button size="small" type="primary" style="margin-top: 8px" @click="openNewAddress">新增地址</el-button>
        </section>

        <section id="security" class="card section">
          <div class="section-head">
            <div class="section-title">个人资料</div>
            <el-button size="small" @click="openProfileEdit">编辑</el-button>
          </div>
          <div class="info-list">
            <div class="info-row">
              <span class="info-label">头像</span>
              <div class="info-value info-avatar">
                <img v-if="auth.profile?.avatarUrl" :src="auth.profile.avatarUrl" alt="头像">
                <span v-else>{{ (auth.profile?.nickname ?? '用').slice(0, 1) }}</span>
              </div>
            </div>
            <div class="info-row">
              <span class="info-label">昵称</span>
              <span class="info-value">{{ auth.profile?.nickname || '未设置' }}</span>
            </div>
            <div class="info-row">
              <span class="info-label">登录账号</span>
              <span class="info-value">{{ auth.profile?.loginName }}</span>
            </div>
          </div>
        </section>

        <section class="card section">
          <div class="section-head">
            <div class="section-title">登录密码</div>
            <el-button size="small" @click="openPasswordEdit">修改密码</el-button>
          </div>
          <div class="info-list">
            <div class="info-row">
              <span class="info-label">密码</span>
              <span class="info-value">已设置（••••••••）</span>
            </div>
          </div>
        </section>

        <section class="card section logout-card">
          <el-button type="danger" plain style="width: 100%" @click="logout">退出登录</el-button>
        </section>
      </div>
    </div>

    <el-dialog v-model="profileEditVisible" title="编辑个人资料" width="460px" align-center>
      <el-form label-position="top">
        <el-form-item label="昵称">
          <el-input v-model="profileForm.nickname" maxlength="64" placeholder="请输入昵称" />
        </el-form-item>
        <el-form-item label="头像">
          <ImageUploader v-model="profileForm.avatarUrl" trigger-text="上传头像" tip="建议正方形图片，支持 jpg / png / webp，单张不超过 5MB" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="profileEditVisible = false">取消</el-button>
        <el-button type="primary" :loading="profileSaving" @click="saveProfile">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="pwdEditVisible" title="修改密码" width="420px" align-center>
      <el-form label-position="top">
        <el-form-item label="原密码">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="至少 8 位，含字母和数字" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdEditVisible = false">取消</el-button>
        <el-button type="primary" :loading="pwdSaving" @click="changePassword">确认修改</el-button>
      </template>
    </el-dialog>

    <AddressFormDialog v-model="addrVisible" :editing="editingAddress" @created="loadAddresses" />
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, type AddressItem, type PageResult, type Profile } from '@shop/shared'
import { http } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import ImageUploader from '@/components/ImageUploader.vue'
import AddressFormDialog from '@/components/AddressFormDialog.vue'

interface NavItem {
  label: string
  to: { path: string; hash?: string }
  hash?: string
}

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)
const profileSaving = ref(false)
const pwdSaving = ref(false)
const profileEditVisible = ref(false)
const pwdEditVisible = ref(false)
const addresses = ref<AddressItem[]>([])
const profileForm = reactive({ nickname: '', avatarUrl: '' })
const pwdForm = reactive({ oldPassword: '', newPassword: '' })
const addrVisible = ref(false)
const editingAddress = ref<AddressItem | null>(null)
const walletBalance = ref('0.00')
const couponCount = ref(0)
const favoriteCount = ref(0)
const orderCounts = reactive<Record<string, number>>({})

const navItems: NavItem[] = [
  { label: '个人首页', to: { path: '/profile' } },
  { label: '我的订单', to: { path: '/orders' } },
  { label: '我的售后', to: { path: '/after-sales' } },
  { label: '我的钱包', to: { path: '/wallet' } },
  { label: '我的优惠券', to: { path: '/coupons' } },
  { label: '我的收藏', to: { path: '/favorites' } },
  { label: '收货地址', to: { path: '/profile', hash: '#address' }, hash: '#address' },
  { label: '账号安全', to: { path: '/profile', hash: '#security' }, hash: '#security' },
  { label: '商家入驻', to: { path: '/merchant-apply' } },
]

const orderShortcuts = [
  { status: 'PENDING_PAY', label: '待付款' },
  { status: 'PAID', label: '待发货' },
  { status: 'SHIPPED', label: '待收货' },
  { status: 'COMPLETED', label: '已完成' },
]

const activeNav = computed(() => {
  if (route.path === '/profile') {
    if (route.hash === '#address') {
      return '收货地址'
    }
    if (route.hash === '#security') {
      return '账号安全'
    }
    return '个人首页'
  }
  if (route.path.startsWith('/orders')) {
    return '我的订单'
  }
  if (route.path.startsWith('/after-sales')) {
    return '我的售后'
  }
  if (route.path.startsWith('/wallet')) {
    return '我的钱包'
  }
  if (route.path.startsWith('/coupons')) {
    return '我的优惠券'
  }
  if (route.path.startsWith('/favorites')) {
    return '我的收藏'
  }
  if (route.path.startsWith('/merchant-apply')) {
    return '商家入驻'
  }
  return ''
})

function onNavClick(item: NavItem) {
  if (!item.hash) {
    return
  }
  nextTick(() => {
    document.querySelector(item.hash as string)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  })
}

function openNewAddress() {
  editingAddress.value = null
  addrVisible.value = true
}

function openEditAddress(a: AddressItem) {
  editingAddress.value = a
  addrVisible.value = true
}

async function loadAddresses() {
  addresses.value = await http.get<AddressItem[]>('/user/addresses')
}

async function loadOrderCounts() {
  const results = await Promise.allSettled(orderShortcuts.map((s) => http.get<PageResult<unknown>>('/orders', {
    params: { status: s.status, page: 1, pageSize: 1 },
  })))
  results.forEach((result, index) => {
    if (result.status === 'fulfilled') {
      orderCounts[orderShortcuts[index].status] = result.value.total
    }
  })
}

async function loadAssets() {
  const [walletRes, couponRes, favoriteRes] = await Promise.allSettled([
    http.get<{ balance: string }>('/user/wallet'),
    http.get<PageResult<unknown>>('/user/coupons/mine', { params: { status: 'UNUSED', pageSize: 1 } }),
    http.get<PageResult<unknown>>('/user/favorites', { params: { pageSize: 1 } }),
  ])
  if (walletRes.status === 'fulfilled') {
    walletBalance.value = walletRes.value.balance
  }
  if (couponRes.status === 'fulfilled') {
    couponCount.value = couponRes.value.total
  }
  if (favoriteRes.status === 'fulfilled') {
    favoriteCount.value = favoriteRes.value.total
  }
}

function openProfileEdit() {
  profileForm.nickname = auth.profile?.nickname ?? ''
  profileForm.avatarUrl = auth.profile?.avatarUrl ?? ''
  profileEditVisible.value = true
}

function openPasswordEdit() {
  pwdForm.oldPassword = ''
  pwdForm.newPassword = ''
  pwdEditVisible.value = true
}

async function saveProfile() {
  if (profileSaving.value) {
    return
  }
  const nickname = profileForm.nickname.trim()
  if (!nickname) {
    ElMessage.warning('请输入昵称')
    return
  }
  profileSaving.value = true
  try {
    const data = await http.put<Profile>('/auth/me', { nickname, avatarUrl: profileForm.avatarUrl || null })
    auth.profile = data
    profileForm.nickname = data.nickname
    profileForm.avatarUrl = data.avatarUrl ?? ''
    profileEditVisible.value = false
    ElMessage.success('资料已保存')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '保存失败')
  } finally {
    profileSaving.value = false
  }
}

async function changePassword() {
  if (pwdSaving.value) {
    return
  }
  if (!pwdForm.oldPassword || !pwdForm.newPassword) {
    ElMessage.warning('请填写原密码和新密码')
    return
  }
  pwdSaving.value = true
  try {
    await http.put('/auth/me/password', { ...pwdForm })
    pwdEditVisible.value = false
    ElMessage.success('密码已修改，请重新登录')
    await auth.logout()
    await router.replace('/login')
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '修改失败')
  } finally {
    pwdSaving.value = false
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
    const results = await Promise.allSettled([loadAddresses(), loadOrderCounts(), loadAssets()])
    const failed = results.find((r) => r.status === 'rejected')
    if (failed && failed.status === 'rejected') {
      ElMessage.error(failed.reason instanceof ApiError ? failed.reason.message : '部分数据加载失败')
    }
  } catch (e) {
    ElMessage.error(e instanceof ApiError ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.profile-layout {
  display: grid;
  grid-template-columns: 176px minmax(0, 1fr);
  align-items: start;
  gap: 12px;
}

.account-nav {
  position: sticky;
  top: 12px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface);
}

.nav-item {
  display: flex;
  align-items: center;
  height: 38px;
  padding: 0 12px;
  border-radius: var(--radius-sm);
  color: var(--text-2);
  font-size: var(--font-sm);
  white-space: nowrap;
}

.nav-item:hover {
  background: var(--brand-soft);
  color: var(--brand);
}

.nav-item.active {
  background: var(--brand-light);
  color: var(--brand);
  font-weight: 700;
}

.profile-main {
  min-width: 0;
}

.user-card {
  display: flex;
  align-items: center;
  gap: 12px;
  border-top: 2px solid var(--brand);
}

.user-meta {
  flex: 1;
  min-width: 0;
}

.avatar {
  width: 52px;
  height: 52px;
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

.order-shortcuts {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}

.shortcut {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 10px 6px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface-subtle);
  transition: border-color 0.18s, color 0.18s, background 0.18s;
}

.shortcut strong {
  font-size: var(--font-xl);
  line-height: 1.1;
  color: var(--brand);
  font-variant-numeric: tabular-nums;
}

.shortcut span {
  font-size: var(--font-xs);
  color: var(--text-2);
}

.shortcut:hover {
  border-color: rgba(225, 37, 27, 0.3);
  background: var(--brand-soft);
}

.shortcut:hover span {
  color: var(--brand);
}

.asset-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.asset-card {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 11px 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface-subtle);
  transition: border-color 0.18s, background 0.18s;
}

.asset-card:hover {
  border-color: rgba(225, 37, 27, 0.3);
  background: var(--brand-soft);
}

.asset-label {
  font-size: var(--font-xs);
  color: var(--color-muted);
}

.asset-card strong {
  font-size: var(--font-lg);
  color: var(--brand);
  font-variant-numeric: tabular-nums;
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

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}

.section-head .section-title {
  margin-bottom: 0;
}

.info-list {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--surface-subtle);
  padding: 2px 12px;
}

.info-row {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 44px;
  padding: 8px 0;
  border-top: 1px dashed var(--color-border);
}

.info-row:first-child {
  border-top: none;
}

.info-label {
  width: 72px;
  flex-shrink: 0;
  font-size: var(--font-sm);
  color: var(--color-muted);
}

.info-value {
  min-width: 0;
  font-size: var(--font-sm);
  color: var(--color-text);
  word-break: break-all;
}

.info-avatar {
  width: 40px;
  height: 40px;
  border-radius: 50%;
  overflow: hidden;
  background: var(--brand-light);
  border: 1px solid rgba(225, 37, 27, 0.25);
  color: var(--brand);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
}

.info-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

@media (max-width: 767px) {
  .profile-layout {
    grid-template-columns: 1fr;
    gap: 8px;
  }

  .account-nav {
    position: static;
    flex-direction: row;
    gap: 4px;
    padding: 6px;
    overflow-x: auto;
  }

  .nav-item {
    height: 34px;
    padding: 0 12px;
    flex-shrink: 0;
    font-size: var(--font-xs);
  }

  .order-shortcuts {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: 6px;
  }

  .shortcut {
    padding: 8px 2px;
  }

  .shortcut strong {
    font-size: var(--font-lg);
  }

  .asset-grid {
    grid-template-columns: 1fr;
  }

  .address-item {
    flex-wrap: wrap;
  }

  .addr-ops {
    flex-wrap: wrap;
  }
}
</style>
