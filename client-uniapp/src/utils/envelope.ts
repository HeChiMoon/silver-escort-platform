export interface ApiResponse<T> { code: number; message: string; data: T; traceId: string; timestamp: number }

const messages: Record<number, string> = {
  40100: '未登录或登录已过期，请重新登录',
  40101: '账号已被停用',
  40103: '访问凭证无效或已过期，请刷新重试',
  42900: '请求过于频繁，请稍后重试',
  42901: '核销码连续错误次数过多，已临时锁定，请稍后重试',
  40102: '用户名或密码错误',
  40302: '陪诊员资质未通过审核',
  40303: '陪诊员已被列入黑名单',
  40902: '订单已被其他陪诊员抢单或状态已变更，请刷新大厅',
  40904: '仍有未归还的重要物件，无法完成订单。请先确认归还。',
  40905: '预约请求正在处理或已发生冲突，请查看我的订单后重试',
  40906: '核销码无效或已过期，请向陪诊员索取新码',
  40907: '存证链完整性校验失败',
}

export class ApiError extends Error {
  constructor(public code: number, message: string, public traceId?: string, public status?: number) {
    super(messages[code] || message)
    this.name = 'ApiError'
  }
}

export function unwrap<T>(raw: unknown, status: number): T {
  let value = raw
  if (typeof value === 'string') {
    try { value = JSON.parse(value) } catch { value = null }
  }
  const body = value as Partial<ApiResponse<T>> | null
  if (body && typeof body.code === 'number') {
    if (body.code === 0 && status >= 200 && status < 300 && 'data' in body) return body.data as T
    if (body.code !== 0) throw new ApiError(body.code, body.message || '请求未成功', body.traceId, status)
  }
  throw new ApiError(status === 401 ? 40100 : -1, `无法读取服务响应（HTTP ${status}）`, undefined, status)
}

export const errorText = (error: unknown) => error instanceof Error ? error.message : '操作未成功，请重试'
