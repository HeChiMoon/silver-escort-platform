import { isAxiosError } from 'axios'
import type { ApiResponse } from '../types/common'

export class ApiError extends Error {
  constructor(message: string, readonly code?: number, readonly traceId?: string, readonly status?: number) {
    super(message)
    this.name = 'ApiError'
  }
}

function isEnvelope(body: unknown): body is ApiResponse<unknown> {
  return typeof body === 'object' && body !== null && 'code' in body && typeof body.code === 'number'
    && 'message' in body && typeof body.message === 'string' && 'data' in body
    && 'traceId' in body && (typeof body.traceId === 'string' || body.traceId === null)
    && 'timestamp' in body && typeof body.timestamp === 'number'
}

export function unwrapResponse<T>(body: ApiResponse<T>): T
export function unwrapResponse(body: unknown): unknown
export function unwrapResponse(body: unknown): unknown {
  if (!isEnvelope(body)) throw new ApiError('服务器响应格式不正确')
  if (body.code !== 0) throw new ApiError(body.message || '操作未完成', body.code, body.traceId ?? undefined)
  return body.data
}

export function normalizeApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error
  if (isAxiosError(error)) {
    const status = error.response?.status
    const body: unknown = error.response?.data
    if (isEnvelope(body) && body.code !== 0) {
      return new ApiError(body.message || '操作未完成', body.code, body.traceId ?? undefined, status)
    }
    if (!status) {
      return new ApiError(error.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '无法连接服务，请检查网络后重试')
    }
    return new ApiError(`请求失败（HTTP ${status}）`, undefined, undefined, status)
  }
  return new ApiError(error instanceof Error ? error.message : '操作未完成')
}

export function errorText(error: unknown): string {
  const normalized = normalizeApiError(error)
  const special: Record<number, string> = { 40103: '资源凭证无效、已过期或已使用，请重新获取', 42900: '请求过于频繁，请稍后重试', 42901: '核销码错误次数过多，操作已暂时锁定' }
  const message = normalized.code ? special[normalized.code] || normalized.message : normalized.message
  const { traceId } = normalized
  return traceId ? `${message}（追踪号：${traceId}）` : message
}
