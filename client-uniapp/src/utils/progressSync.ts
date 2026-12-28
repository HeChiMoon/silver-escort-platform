import type { CustodyItem, ExtraCharge, IncrementalMilestones, Milestone, OrderStatus } from '../api/models'
import { errorText } from './envelope'

export type SyncMode = 'sse' | 'poll'
export interface ProgressUpdate { status?: OrderStatus; milestones: Milestone[]; message?: unknown }
export type StreamResolver = () => Promise<string>
interface Source extends Pick<EventTarget, 'addEventListener' | 'removeEventListener'> { close(): void }
interface Options {
  cursor: number; url: string; source?: (url: string) => Source; poll: (afterId: number) => Promise<IncrementalMilestones>
  update: (value: ProgressUpdate) => void; mode: (mode: SyncMode) => void; error?: (message: string) => void
  custody?: (item: CustodyItem) => void; charge?: (charge: ExtraCharge) => void; message?: (value: unknown) => void; resolveStreamUrl?: StreamResolver
}
const eventNames = ['ORDER_SNAPSHOT', 'ORDER_GRABBED', 'MILESTONE_RECORDED', 'ORDER_STATUS_CHANGED', 'ORDER_RATED', 'CUSTODY_EVENT', 'EXTRA_CHARGE_EVENT', 'ORDER_MESSAGE']

export const browserEventSource = () => typeof window !== 'undefined' && typeof EventSource !== 'undefined'
  ? (url: string) => new EventSource(url)
  : undefined

export function startProgressSync(options: Options) {
  let cursor = options.cursor
  let stopped = false
  let source: Source | undefined
  let timer: ReturnType<typeof setTimeout> | undefined

  function receive(event: Event) {
    if (stopped) return
    let payload: { status?: OrderStatus; orderStatus?: OrderStatus; milestone?: Milestone; milestones?: Milestone[]; item?: CustodyItem; charge?: ExtraCharge; message?: unknown } | undefined
    try { payload = JSON.parse((event as MessageEvent<string>).data).payload } catch { return }
    if (!payload) return
    if (event.type === 'CUSTODY_EVENT') { if (payload.item) options.custody?.(payload.item); return }
    if (event.type === 'EXTRA_CHARGE_EVENT') { if (payload.charge) options.charge?.(payload.charge); return }
    if (event.type === 'ORDER_MESSAGE') { options.message?.(payload.message ?? payload); return }
    const milestones = payload.milestones ?? (payload.milestone ? [payload.milestone] : [])
    for (const milestone of milestones) cursor = Math.max(cursor, milestone.id)
    options.update({ status: payload.orderStatus ?? payload.status, milestones })
  }

  function close() {
    if (!source) return
    for (const name of eventNames) source.removeEventListener(name, receive)
    source.removeEventListener('error', startPolling)
    source.close()
    source = undefined
  }

  async function poll() {
    let delay = 4000
    try {
      const value = await options.poll(cursor)
      if (stopped) return
      if (value.hasMore && value.latestMilestoneId > cursor) delay = 0
      cursor = Math.max(cursor, value.latestMilestoneId)
      options.error?.('')
      options.update({ status: value.orderStatus, milestones: value.milestones })
    } catch (error) {
      if (!stopped) options.error?.(errorText(error))
    } finally {
      if (!stopped) timer = setTimeout(poll, delay)
    }
  }

  function startPolling() {
    if (stopped) return
    close()
    options.mode('poll')
    timer = setTimeout(poll, 0)
  }

  async function open() {
    try {
      const stream = options.resolveStreamUrl ? await options.resolveStreamUrl() : options.url
      if (stopped) return
      if (options.source && stream) {
      source = options.source(stream)
      for (const name of eventNames) source.addEventListener(name, receive)
      source.addEventListener('error', startPolling)
      options.mode('sse')
      } else startPolling()
    } catch { startPolling() }
  }

  void open()

  return () => {
    stopped = true
    clearTimeout(timer)
    close()
  }
}
