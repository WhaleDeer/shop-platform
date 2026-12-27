import { createHttp } from '@shop/shared'

export const http = createHttp({
  baseURL: '/api',
  tokenKey: 'shop_user_auth',
  onSessionExpired: () => {
    const path = window.location.pathname
    if (path !== '/login' && path !== '/register') {
      window.location.href = '/login'
    }
  }
})
