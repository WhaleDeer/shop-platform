import axios, { AxiosError, AxiosInstance, AxiosRequestConfig, InternalAxiosRequestConfig } from 'axios'
import { AuthTokens, createTokenStore } from './auth'

export class ApiError extends Error {
  errorCode: string
  status: number

  constructor(message: string, errorCode: string, status: number) {
    super(message)
    this.name = 'ApiError'
    this.errorCode = errorCode
    this.status = status
  }
}

export interface HttpOptions {
  baseURL?: string
  tokenKey: string
  onSessionExpired?: () => void
}

export interface ApiClient {
  get<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<T>
  post<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  put<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  delete<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<T>
  raw: AxiosInstance
}

interface RetryConfig extends InternalAxiosRequestConfig {
  _retried?: boolean
}

interface ApiEnvelope {
  code: number
  errorCode?: string
  message?: string
  data?: unknown
}

function isApiEnvelope(value: unknown): value is ApiEnvelope {
  if (typeof value !== 'object' || value === null || !('code' in value)) {
    return false
  }
  return typeof value.code === 'number'
}

export function createHttp(options: HttpOptions): ApiClient {
  const baseURL = options.baseURL ?? '/api'
  const tokenStore = createTokenStore(options.tokenKey)
  const http = axios.create({ baseURL, timeout: 30000 })
  let refreshing: Promise<string | null> | null = null

  const refreshAccessToken = (): Promise<string | null> => {
    if (!refreshing) {
      refreshing = (async () => {
        const tokens = tokenStore.get()
        if (!tokens?.refreshToken) {
          return null
        }
        try {
          const resp = await axios.post<unknown>(`${baseURL}/auth/refresh`, { refreshToken: tokens.refreshToken })
          const body = resp.data
          if (isApiEnvelope(body) && body.code === 0 && body.data && typeof body.data === 'object') {
            const data = body.data as Partial<AuthTokens>
            if (typeof data.accessToken === 'string' && typeof data.refreshToken === 'string') {
              tokenStore.set({ accessToken: data.accessToken, refreshToken: data.refreshToken })
              return data.accessToken
            }
          }
          return null
        } catch {
          return null
        } finally {
          refreshing = null
        }
      })()
    }
    return refreshing
  }

  http.interceptors.request.use((config) => {
    const token = tokenStore.getAccessToken()
    if (token) {
      config.headers.set('Authorization', `Bearer ${token}`)
    }
    return config
  })

  http.interceptors.response.use(
    (response) => response,
    async (error: AxiosError<unknown>) => {
      const response = error.response
      const config = error.config as RetryConfig | undefined
      if (!response) {
        throw new ApiError('网络错误，请检查服务是否可用', 'NETWORK_ERROR', 0)
      }
      const url = config?.url ?? ''
      // 仅登录/注册/验证码/刷新/登出这些认证端点不尝试刷新；/auth/me 等业务接口 401 应先用 refresh 续期
      const noRefreshAuth = url.includes('/auth/login') || url.includes('/auth/register')
        || url.includes('/auth/sms-code') || url.includes('/auth/refresh') || url.includes('/auth/logout')
      if (response.status === 401 && config && !config._retried && !noRefreshAuth) {
        config._retried = true
        const token = await refreshAccessToken()
        if (token) {
          config.headers.set('Authorization', `Bearer ${token}`)
          return http.request(config)
        }
        tokenStore.set(null)
        options.onSessionExpired?.()
      } else if (response.status === 401 && !url.includes('/auth/login')) {
        tokenStore.set(null)
        options.onSessionExpired?.()
      }
      const body = response.data
      const envelope = isApiEnvelope(body) ? body : null
      throw new ApiError(envelope?.message ?? `请求失败(${response.status})`, envelope?.errorCode ?? 'ERROR', response.status)
    }
  )

  // 响应拦截器只处理错误与令牌刷新；统一在 request 中解包 {code,data}
  const request = async <T>(config: AxiosRequestConfig): Promise<T> => {
    const resp = await http.request<unknown>(config)
    if (config.responseType === 'blob') {
      return resp as unknown as T
    }
    const body = resp.data
    if (isApiEnvelope(body)) {
      if (body.code === 0) {
        return body.data as T
      }
      throw new ApiError(body.message ?? '请求失败', body.errorCode ?? 'ERROR', body.code)
    }
    return body as T
  }

  return {
    get: <T>(url: string, config?: AxiosRequestConfig) => request<T>({ ...config, url, method: 'GET' }),
    post: <T>(url: string, data?: unknown, config?: AxiosRequestConfig) => request<T>({ ...config, url, data, method: 'POST' }),
    put: <T>(url: string, data?: unknown, config?: AxiosRequestConfig) => request<T>({ ...config, url, data, method: 'PUT' }),
    delete: <T>(url: string, config?: AxiosRequestConfig) => request<T>({ ...config, url, method: 'DELETE' }),
    raw: http
  }
}

export { createTokenStore }
export type { AuthTokens }
