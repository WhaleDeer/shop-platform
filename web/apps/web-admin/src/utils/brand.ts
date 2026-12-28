import { ref } from 'vue'

export const siteName = ref('鲸鹿商城')

let started = false

/** 从公开配置读取站点名称，失败保持默认展示。 */
export async function loadSiteName() {
  if (started) {
    return
  }
  started = true
  try {
    const res = await fetch('/api/config/public')
    if (!res.ok) {
      return
    }
    const body = await res.json()
    const name = String(body?.data?.siteName ?? '').trim()
    if (name) {
      siteName.value = name
    }
  } catch {
    // 站点名读取失败不阻塞页面
  }
}
