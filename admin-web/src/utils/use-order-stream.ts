import { onScopeDispose, ref, watch } from 'vue'
import { issueResourceTicket } from '../api/admin'
import { errorText } from '../api/response'
import { useSessionStore } from '../stores/session'
import { progressEvents } from '../types/orders'
import type { OrderProgressEvent } from '../types/orders'
import { orderStreamTicketUrl } from './authenticated-url'

export function useOrderStream(refresh: () => void) {
  const session = useSessionStore()
  const state = ref<'off' | 'connecting' | 'live' | 'retrying' | 'unavailable'>('off')
  const lastEvent = ref<Pick<OrderProgressEvent, 'eventType' | 'publishedAt'> | null>(null)
  const streamError = ref('')
  let source: EventSource | null = null
  let refreshTimer: ReturnType<typeof setTimeout> | undefined
  let generation = 0

  function stop() {
    generation += 1
    clearTimeout(refreshTimer)
    refreshTimer = undefined
    source?.close()
    source = null
    state.value = 'off'
    lastEvent.value = null
    streamError.value = ''
  }

  async function start(orderId: number) {
    stop()
    const current = generation
    if (!session.token || typeof EventSource === 'undefined') {
      state.value = 'unavailable'
      streamError.value = '当前环境无法建立实时连接'
      return
    }
    state.value = 'connecting'
    try {
      const issued = await issueResourceTicket('ORDER_STREAM', String(orderId))
      if (current !== generation || !session.token) return
      const connection = new EventSource(orderStreamTicketUrl(orderId, issued.ticket))
      source = connection
      connection.onopen = () => {
        if (source === connection) state.value = 'live'
      }
      connection.onerror = () => {
        if (source !== connection) return
        connection.close()
        source = null
        state.value = 'unavailable'
        streamError.value = '实时连接已断开，请点击重试以获取新凭证'
      }
      for (const eventType of progressEvents) {
        connection.addEventListener(eventType, (message: MessageEvent<string>) => {
          if (source !== connection) return
          try {
            const event: OrderProgressEvent = JSON.parse(message.data)
            if (event.orderId !== orderId || event.eventType !== eventType) return
            lastEvent.value = { eventType, publishedAt: event.publishedAt }
            if (!refreshTimer) refreshTimer = setTimeout(() => {
              refreshTimer = undefined
              refresh()
            }, 180)
          } catch {
            return
          }
        })
      }
    } catch (cause) {
      if (current !== generation) return
      state.value = 'unavailable'
      streamError.value = errorText(cause)
    }
  }

  watch(() => session.token, stop, { flush: 'sync' })
  onScopeDispose(stop)
  return { state, lastEvent, streamError, start, stop }
}
