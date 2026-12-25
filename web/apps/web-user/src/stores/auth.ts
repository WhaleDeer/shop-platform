import { defineStore } from 'pinia'
import { createTokenStore, type Profile, type TokenResponse } from '@shop/shared'
import { http } from '@/api/http'

const tokenStore = createTokenStore('shop_user_auth')

export const useAuthStore = defineStore('auth', {
  state: () => ({
    profile: null as Profile | null,
    loaded: false
  }),
  getters: {
    isLogin(): boolean {
      return !!this.profile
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
    async register(payload: { phone: string; code: string; password: string; nickname?: string }) {
      const data = await http.post<TokenResponse>('/auth/register', payload)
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
      try {
        this.profile = await http.get<Profile>('/auth/me')
      } catch {
        tokenStore.set(null)
        this.profile = null
      }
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
