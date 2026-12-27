import { createHttp } from '@shop/shared'

export const http = createHttp({
  baseURL: '/api',
  tokenKey: 'shop_admin_auth',
  onSessionExpired: () => {
    if (!window.location.pathname.endsWith('/login')) {
      const relative = window.location.pathname.replace(/^\/admin/, '') + window.location.search
      window.location.href = `${import.meta.env.BASE_URL}login?redirect=${encodeURIComponent(relative)}`
    }
  }
})
