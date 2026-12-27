import { defineStore } from 'pinia'
import type { CartItem } from '@shop/shared'
import { http } from '@/api/http'

export const useCartStore = defineStore('cart', {
  state: () => ({
    items: [] as CartItem[],
    loaded: false,
    loading: false
  }),
  getters: {
    count(state): number {
      return state.items.reduce((sum, item) => sum + item.quantity, 0)
    },
    badge(state): string {
      const count = state.items.reduce((sum, item) => sum + item.quantity, 0)
      return count > 99 ? '99+' : String(count)
    }
  },
  actions: {
    async load(force = false) {
      if (this.loaded && !force) {
        return
      }
      if (this.loading) {
        return
      }
      this.loading = true
      try {
        this.items = await http.get<CartItem[]>('/cart')
        this.loaded = true
      } finally {
        this.loading = false
      }
    },
    updateItem(id: number, patch: Partial<CartItem>) {
      const item = this.items.find((i) => i.id === id)
      if (item) {
        Object.assign(item, patch)
      }
    },
    removeItem(id: number) {
      this.items = this.items.filter((i) => i.id !== id)
    },
    reset() {
      this.items = []
      this.loaded = false
      this.loading = false
    }
  }
})
