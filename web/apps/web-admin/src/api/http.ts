import { createHttp } from '@shop/shared'

export const http = createHttp({
  baseURL: '/api',
  tokenKey: 'shop_admin_auth',
  onSessionExpired: () => {
    if (!window.location.pathname.endsWith('/login')) {
      window.location.href = `${import.meta.env.BASE_URL}login`
    }
  }
})
