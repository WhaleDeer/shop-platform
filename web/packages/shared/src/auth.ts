export interface AuthTokens {
  accessToken: string
  refreshToken: string
}

export function createTokenStore(tokenKey: string) {
  return {
    get(): AuthTokens | null {
      try {
        const raw = localStorage.getItem(tokenKey)
        return raw ? (JSON.parse(raw) as AuthTokens) : null
      } catch {
        return null
      }
    },
    set(tokens: AuthTokens | null) {
      if (tokens) {
        localStorage.setItem(tokenKey, JSON.stringify(tokens))
      } else {
        localStorage.removeItem(tokenKey)
      }
    },
    getAccessToken(): string | null {
      return this.get()?.accessToken ?? null
    }
  }
}
