import { onScopeDispose, ref, watch } from 'vue'
import { useSessionStore } from '../stores/session'
import { progressEvents } from '../types/orders'
import type { OrderProgressEvent } from '../types/orders'
import { orderStreamUrl } from './authenticated-url'

export function useOrderStream(refresh: () => void) {
  const session = useSessionStore()
  const state = ref<'off' | 'connecting' | 'live' | 'retrying' | 'unavailable'>('off')
  const lastEvent = ref<Pick<OrderProgressEvent, 'eventType' | 'publishedAt'> | null>(null)
  let source: EventSource | null = null
  let refreshTimer: ReturnType<typeof setTimeout> | undefined

  function stop() {
    clearTimeout(refreshTimer)
    refreshTimer = undefined
    source?.close()
    source = null
    state.value = 'off'
    lastEvent.value = null
  }

  function start(orderId: number) {
    stop()
    if (!session.token || typeof EventSource === 'undefined') {
      state.value = 'unavailable'
      return
    }
    const connection = new EventSource(orderStreamUrl(orderId, session.token))
    source = connection
    state.value = 'connecting'
    connection.onopen = () => {
      if (source === connection) state.value = 'live'
    }
    connection.onerror = () => {
      if (source !== connection) return
      if (connection.readyState === EventSource.CLOSED) {
        stop()
        state.value = 'unavailable'
      } else state.value = 'retrying'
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
  }

  watch(() => session.token, stop, { flush: 'sync' })
  onScopeDispose(stop)
  return { state, lastEvent, start, stop }
}
