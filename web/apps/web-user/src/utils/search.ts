export const SEARCH_HISTORY_KEY = 'shop_search_history'
export const HOT_WORDS = ['降噪耳机', '华为', '连衣裙', '空气炸锅', '咖啡']
const MAX_HISTORY = 8

export function readSearchHistory(): string[] {
  try {
    const raw = localStorage.getItem(SEARCH_HISTORY_KEY)
    const list = raw ? JSON.parse(raw) : []
    return Array.isArray(list) ? list.filter((item): item is string => typeof item === 'string' && item.trim().length > 0).slice(0, MAX_HISTORY) : []
  } catch {
    return []
  }
}

export function saveSearchHistory(keyword: string): string[] {
  const kw = keyword.trim()
  if (!kw) {
    return readSearchHistory()
  }
  const next = [kw, ...readSearchHistory().filter((item) => item !== kw)].slice(0, MAX_HISTORY)
  try {
    localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(next))
  } catch {
    // 隐私模式或存储已满时忽略
  }
  return next
}

export function clearSearchHistory() {
  try {
    localStorage.removeItem(SEARCH_HISTORY_KEY)
  } catch {
    // 忽略
  }
}
