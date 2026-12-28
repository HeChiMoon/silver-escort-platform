import { issueResourceTicket } from '../api/admin'

interface CachedTicket {
  ticket: string
  expiresAt: number
}

const cache = new Map<string, CachedTicket>()
let activeToken = ''

export async function fileTicket(fileName: string, sessionToken: string): Promise<string> {
  if (!sessionToken) throw new Error('登录状态已失效，请重新登录')
  if (activeToken !== sessionToken) {
    cache.clear()
    activeToken = sessionToken
  }
  const key = `${sessionToken}\u0000${fileName}`
  const existing = cache.get(key)
  if (existing && existing.expiresAt > Date.now()) return existing.ticket
  const response = await issueResourceTicket('FILE', fileName)
  if (activeToken !== sessionToken) throw new Error('登录状态已变化，请重新加载照片')
  cache.set(key, { ticket: response.ticket, expiresAt: Date.now() + Math.max(5, response.expiresInSeconds - 15) * 1000 })
  return response.ticket
}

export function clearTicketCache(): void {
  cache.clear()
  activeToken = ''
}
