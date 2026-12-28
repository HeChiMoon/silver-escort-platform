import { createPinia, defineStore } from 'pinia'
import type { AuthToken, MobileRole, UserProfile } from '../api/models'
import { clearResourceTicketCache } from '../api/http'

const key = 'silver.session'
export const pinia = createPinia()
export const loginPage = '/pages/login/index'
export const home = (role: MobileRole) => role === 'ESCORT' ? '/pages/escort/hall' : '/pages/family/orders'

export const useSession = defineStore('session', {
  state: () => ({ ready: false, token: '', user: null as UserProfile | null }),
  actions: {
    restore() {
      if (this.ready) return
      this.ready = true
      const saved = uni.getStorageSync(key)
      if (saved?.expiresAt > Date.now() && saved?.token && ['FAMILY', 'ESCORT'].includes(saved?.user?.role)) {
        this.token = saved.token
        this.user = saved.user
      } else uni.removeStorageSync(key)
    },
    signIn(value: AuthToken) {
      if (value.user.role === 'ADMIN') throw new Error('管理员请使用平台管理台')
      this.token = value.accessToken
      this.user = value.user
      this.ready = true
      uni.setStorageSync(key, { token: this.token, user: this.user, expiresAt: Date.now() + value.expiresInSeconds * 1000 })
      uni.reLaunch({ url: home(value.user.role) })
    },
    signOut() {
      clearResourceTicketCache()
      this.token = ''
      this.user = null
      uni.removeStorageSync(key)
      uni.reLaunch({ url: loginPage })
    },
  },
})

export function sessionFor(role?: MobileRole) {
  const session = useSession(pinia)
  session.restore()
  const current = session.user?.role
  if (!session.token || (current !== 'FAMILY' && current !== 'ESCORT')) {
    uni.reLaunch({ url: loginPage })
    return undefined
  }
  if (role && current !== role) {
    uni.reLaunch({ url: home(current) })
    return undefined
  }
  return session
}
