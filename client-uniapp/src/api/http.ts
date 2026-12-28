import { pinia, useSession } from '../stores/session'
import { ApiError, unwrap } from '../utils/envelope'
import type { ResourceTicket, ResourceType, Upload } from './models'

const originKey = 'silver.apiOrigin'
const configuredOrigin = import.meta.env.VITE_API_BASE_URL || ''
export const isWeixin = () => uni.getSystemInfoSync().uniPlatform === 'mp-weixin'
export const apiOrigin = () => String(uni.getStorageSync(originKey) || configuredOrigin).trim().replace(/\/+$/, '')

export function saveOrigin(value: string) {
  const origin = value.trim().replace(/\/+$/, '')
  if (origin && !/^https?:\/\/[a-zA-Z0-9.-]+(?::\d{1,5})?$/.test(origin)) {
    throw new Error('请输入完整的 HTTP(S) 服务地址，不含路径')
  }
  if (origin) uni.setStorageSync(originKey, origin)
  else uni.removeStorageSync(originKey)
}

function url(path: string) {
  const origin = apiOrigin()
  if (!origin && isWeixin()) throw new Error('请在登录页设置小程序可访问的 API 地址')
  return `${origin}${path}`
}

function response<T>(raw: unknown, status: number, token: string): T {
  try { return unwrap<T>(raw, status) } catch (error) {
    if (error instanceof ApiError && [40100, 40101].includes(error.code) && token) {
      const session = useSession(pinia)
      if (session.token === token) session.signOut()
    }
    throw error
  }
}

export function request<T>(path: string, options: {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'; body?: Record<string, unknown> | object
  public?: boolean; headers?: Record<string, string>
} = {}): Promise<T> {
  const token = options.public ? '' : useSession(pinia).token
  return new Promise((resolve, reject) => uni.request({
    url: url(path), method: options.method ?? 'GET', data: options.body,
    header: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}), ...options.headers },
    timeout: 15000,
    success: result => {
      try { resolve(response<T>(result.data, result.statusCode, token)) } catch (error) { reject(error) }
    },
    fail: () => reject(new Error('无法连接服务，请检查网络或 API 地址')),
  }))
}

export function choosePhoto(): Promise<string | undefined> {
  return new Promise((resolve, reject) => uni.chooseImage({
    count: 1, sizeType: ['compressed'], sourceType: ['camera', 'album'],
    success: result => resolve(Array.isArray(result.tempFilePaths) ? result.tempFilePaths[0] : result.tempFilePaths),
    fail: error => error.errMsg.includes('cancel') ? resolve(undefined) : reject(new Error('无法打开相机或相册，请检查权限')),
  }))
}

export function uploadPhoto(filePath: string): Promise<Upload> {
  const token = useSession(pinia).token
  return new Promise((resolve, reject) => uni.uploadFile({
    url: url('/api/v1/files/upload'), filePath, name: 'file', header: { Authorization: `Bearer ${token}` },
    success: result => {
      try { resolve(response<Upload>(result.data, result.statusCode, token)) } catch (error) { reject(error) }
    },
    fail: () => reject(new Error('照片上传未成功，请检查网络后重试')),
  }))
}

const ticketCache = new Map<string, { ticket: string; expiresAt: number }>()

export function clearResourceTicketCache() {
  ticketCache.clear()
}

export async function issueResourceTicket(resourceType: ResourceType, resourceId: string) {
  return request<ResourceTicket>('/api/v1/auth/resource-tickets', { method: 'POST', body: { resourceType, resourceId } })
}

function fileName(rawPath?: string | null) {
  const match = rawPath?.match(/^\/api\/v1\/files\/([a-zA-Z0-9_.-]+)$/)
  const name = match?.[1] || ''
  if (!name || name === '.' || name === '..' || /^\.+$/.test(name) || name.includes('..') || /[/\\]/.test(name)) return ''
  return name
}

export async function resolveProtectedPhoto(rawPath?: string | null): Promise<string> {
  const name = fileName(rawPath)
  const token = useSession(pinia).token
  const origin = apiOrigin()
  if (!name || !token || (!origin && isWeixin())) return ''
  const key = `${token}:${name}`
  const cached = ticketCache.get(key)
  if (cached && cached.expiresAt > Date.now()) return `${origin}/api/v1/files/${name}?ticket=${encodeURIComponent(cached.ticket)}`
  const result = await issueResourceTicket('FILE', name)
  ticketCache.set(key, { ticket: result.ticket, expiresAt: Date.now() + Math.min(45000, result.expiresInSeconds * 1000) })
  return `${origin}/api/v1/files/${name}?ticket=${encodeURIComponent(result.ticket)}`
}

export async function resolveStreamUrl(orderId: number): Promise<string> {
  const token = useSession(pinia).token
  const origin = apiOrigin()
  if (isWeixin() || !token) return ''
  const result = await issueResourceTicket('ORDER_STREAM', String(orderId))
  return `${origin}/api/v1/orders/${orderId}/stream?ticket=${encodeURIComponent(result.ticket)}`
}
