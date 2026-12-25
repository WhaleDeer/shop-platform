import { createHttp } from '@shop/shared'

export const http = createHttp({
  baseURL: '/api',
  tokenKey: 'shop_user_auth',
  onSessionExpired: () => {
    if (!window.location.pathname.endsWith('/login')) {
      window.location.href = '/login'
    }
  }
})
