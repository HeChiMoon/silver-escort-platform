import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { AuthTokenResponse, UserProfile } from '../types/admin'
import { clearTicketCache } from '../utils/ticket-cache'

interface Session {
  accessToken: string
  expiresAt: number
  user: UserProfile
}

const storageKey = 'silver-escort-admin-session'

function restoredSession(): Session | null {
  try {
    const value = sessionStorage.getItem(storageKey)
    if (!value) return null
    const saved: Session | null = JSON.parse(value)
    if (saved?.user?.role === 'ADMIN' && saved.user.enabled && saved.expiresAt > Date.now() && saved.accessToken) return saved
    sessionStorage.removeItem(storageKey)
  } catch {
    return null
  }
  return null
}

export const useSessionStore = defineStore('session', () => {
  const session = ref<Session | null>(restoredSession())
  const user = computed(() => session.value?.user ?? null)
  const token = computed(() => session.value?.accessToken ?? '')
  let expiryTimer: ReturnType<typeof setTimeout> | undefined

  function isAuthenticated() {
    return Boolean(session.value && session.value.expiresAt > Date.now())
  }

  function clear() {
    clearTicketCache()
    clearTimeout(expiryTimer)
    session.value = null
    try { sessionStorage.removeItem(storageKey) } catch { return }
  }

  function scheduleExpiry() {
    clearTimeout(expiryTimer)
    if (session.value) expiryTimer = setTimeout(() => {
      if (isAuthenticated()) scheduleExpiry()
      else clear()
    }, Math.max(0, Math.min(2147483647, session.value.expiresAt - Date.now())))
  }

  function signIn(auth: AuthTokenResponse) {
    if (auth.user.role !== 'ADMIN' || !auth.user.enabled) throw new Error('仅启用的平台管理员可登录管理台')
    if (!auth.accessToken || !Number.isFinite(auth.expiresInSeconds) || auth.expiresInSeconds <= 0) throw new Error('登录凭证无效，请重试')
    clearTicketCache()
    session.value = { accessToken: auth.accessToken, expiresAt: Date.now() + auth.expiresInSeconds * 1000, user: auth.user }
    scheduleExpiry()
    try { sessionStorage.setItem(storageKey, JSON.stringify(session.value)) } catch { return }
  }

  scheduleExpiry()
  return { user, token, isAuthenticated, signIn, clear }
})
