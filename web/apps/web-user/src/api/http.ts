import { createHttp } from '@shop/shared'

export const http = createHttp({
  baseURL: '/api',
  tokenKey: 'shop_user_auth',
  onSessionExpired: () => {
    const path = window.location.pathname
    if (path !== '/login' && path !== '/register') {
      const redirect = encodeURIComponent(path + window.location.search)
      window.location.href = `/login?redirect=${redirect}`
    }
  }
})
