import { defineStore } from 'pinia'
import { createTokenStore, type Profile, type TokenResponse } from '@shop/shared'
import { http } from '@/api/http'

const tokenStore = createTokenStore('shop_admin_auth')

export type PanelRole = 'ADMIN' | 'MERCHANT' | 'ERP'

export const useAuthStore = defineStore('auth', {
  state: () => ({
    profile: null as Profile | null,
    loaded: false
  }),
  getters: {
    isAdmin(state): boolean {
      return !!state.profile?.adminLevel
    },
    isSuper(state): boolean {
      return state.profile?.adminLevel === 'SUPER'
    },
    staff(state) {
      return state.profile?.staff ?? null
    },
    merchantFrozen(state): boolean {
      return state.profile?.staff?.status === 'FROZEN'
    },
    role(state): PanelRole | null {
      if (!state.profile) {
        return null
      }
      if (state.profile.adminLevel) {
        return 'ADMIN'
      }
      const st = state.profile.staff
      if (!st || st.staffStatus !== 'ACTIVE') {
        return null
      }
      return st.dept
    },
    canFinance(): boolean {
      const st = this.staff
      if (this.role === 'MERCHANT' && st?.staffRole === 'OWNER') {
        return true
      }
      return this.role === 'ERP' && st?.staffRole === 'FINANCE'
    },
    homePath(): string {
      switch (this.role) {
        case 'ADMIN':
          return '/platform/dashboard'
        case 'ERP':
          return '/erp/dashboard'
        case 'MERCHANT':
          return '/merchant/dashboard'
        default:
          return '/login'
      }
    }
  },
  actions: {
    async login(loginName: string, password: string) {
      const data = await http.post<TokenResponse>('/auth/login', { loginName, password })
      tokenStore.set({ accessToken: data.accessToken, refreshToken: data.refreshToken })
      this.profile = data.profile
      this.loaded = true
      return data.profile
    },
    async fetchProfile(force = false) {
      if (this.loaded && !force) {
        return this.profile
      }
      if (!tokenStore.get()) {
        return null
      }
      this.profile = await http.get<Profile>('/auth/me')
      this.loaded = true
      return this.profile
    },
    async logout() {
      try {
        const tokens = tokenStore.get()
        if (tokens) {
          await http.post('/auth/logout', { refreshToken: tokens.refreshToken })
        }
      } catch {
        // 忽略登出接口错误
      }
      tokenStore.set(null)
      this.profile = null
      this.loaded = false
    }
  }
})
