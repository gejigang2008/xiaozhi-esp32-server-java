import { http } from './request'

// 注意：axios baseURL 已经是 /api（见 .env 的 VITE_API_BASE_URL），这里不要重复加 /api
/** 查询全局系统提示词 */
export function getGlobalPrompt() {
  return http.get<{ content: string }>('/global-prompt')
}

/** 保存全局系统提示词 */
export function saveGlobalPrompt(content: string) {
  return http.put('/global-prompt', { content })
}
