import axios from 'axios'
import { useSessionStore } from '../stores/session'
import type { ApiResponse } from '../types/common'
import { normalizeApiError, unwrapResponse } from './response'

const client = axios.create({ baseURL: '/api/v1', timeout: 15000 })

async function request<T>(method: 'get' | 'post', url: string, data?: object, params?: object, signal?: AbortSignal): Promise<T> {
  const session = useSessionStore()
  const token = url === '/auth/login' ? '' : session.token
  try {
    const response = await client.request<ApiResponse<T>>({
      method, url, data, params, signal,
      headers: token ? { Authorization: `Bearer ${token}` } : undefined,
    })
    return unwrapResponse(response.data)
  } catch (error) {
    const normalized = normalizeApiError(error)
    if (normalized.status === 401 && token && token === session.token) session.clear()
    throw normalized
  }
}

export const get = <T>(url: string, params?: object, signal?: AbortSignal) => request<T>('get', url, undefined, params, signal)
export const post = <T>(url: string, data?: object) => request<T>('post', url, data)
