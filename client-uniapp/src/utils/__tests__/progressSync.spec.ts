import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { startProgressSync } from '../progressSync'
import type { IncrementalMilestones } from '../../api/models'

const batch = (latestMilestoneId = 9, hasMore = false): IncrementalMilestones => ({
  orderId: 1, orderStatus: 'IN_SERVICE', latestMilestoneId, hasMore, milestones: [],
})

beforeEach(() => { vi.useFakeTimers() })
afterEach(() => { vi.useRealTimers() })

it('opens SSE, processes named events and falls back using its cursor', async () => {
  const source = new EventTarget()
  const close = vi.fn()
  const mode = vi.fn()
  const update = vi.fn()
  const poll = vi.fn().mockResolvedValue(batch())
  const stop = startProgressSync({ url: '/stream', cursor: 2, source: () => Object.assign(source, { close }), poll, mode, update })
  expect(mode).toHaveBeenLastCalledWith('sse')
  source.dispatchEvent(new MessageEvent('MILESTONE_RECORDED', { data: JSON.stringify({
    eventType: 'MILESTONE_RECORDED', orderId: 1, payload: { orderStatus: 'IN_SERVICE', milestone: { id: 7 } },
  }) }))
  expect(update).toHaveBeenCalledWith({ status: 'IN_SERVICE', milestones: [{ id: 7 }] })
  source.dispatchEvent(new Event('error'))
  await vi.advanceTimersByTimeAsync(0)
  expect(close).toHaveBeenCalledOnce()
  expect(poll).toHaveBeenCalledWith(7)
  expect(mode).toHaveBeenLastCalledWith('poll')
  await vi.advanceTimersByTimeAsync(4000)
  expect(poll).toHaveBeenLastCalledWith(9)
  stop()
  await vi.advanceTimersByTimeAsync(8000)
  expect(poll).toHaveBeenCalledTimes(2)
})

it('starts incremental paging without SSE and ignores results after cleanup', async () => {
  let resolve!: (value: IncrementalMilestones) => void
  const poll = vi.fn().mockResolvedValueOnce(batch(9, true)).mockImplementationOnce(() => new Promise(done => { resolve = done }))
  const update = vi.fn()
  const mode = vi.fn()
  const stop = startProgressSync({ url: '', cursor: 3, poll, mode, update })
  await vi.advanceTimersByTimeAsync(1)
  expect(mode).toHaveBeenCalledWith('poll')
  expect(poll.mock.calls).toEqual([[3], [9]])
  stop()
  resolve(batch(10))
  await vi.advanceTimersByTimeAsync(8000)
  expect(update).toHaveBeenCalledOnce()
  expect(poll).toHaveBeenCalledTimes(2)
})

it('delivers ORDER_MESSAGE events', () => {
  const source = Object.assign(new EventTarget(), { close: vi.fn() })
  const message = vi.fn()
  const stop = startProgressSync({ url: '/stream', cursor: 0, source: () => source, poll: vi.fn().mockResolvedValue(batch()), mode: vi.fn(), update: vi.fn(), message })
  source.dispatchEvent(new MessageEvent('ORDER_MESSAGE', { data: JSON.stringify({ payload: { message: { id: 4 } } }) }))
  expect(message).toHaveBeenCalledWith({ id: 4 })
  stop()
})

it('awaits a stream resolver and falls back when ticket opening fails', async () => {
  const source = Object.assign(new EventTarget(), { close: vi.fn() })
  const resolveStreamUrl = vi.fn().mockRejectedValue(new Error('ticket failed'))
  const poll = vi.fn().mockResolvedValue(batch())
  startProgressSync({ url: '', cursor: 2, source: () => source, resolveStreamUrl, poll, mode: vi.fn(), update: vi.fn() })
  await vi.advanceTimersByTimeAsync(0)
  expect(resolveStreamUrl).toHaveBeenCalledOnce()
  expect(poll).toHaveBeenCalledWith(2)
})

it('closes SSE on cleanup without starting a fallback', async () => {
  const source = new EventTarget()
  const close = vi.fn()
  const poll = vi.fn()
  const stop = startProgressSync({ url: '/stream', cursor: 0, source: () => Object.assign(source, { close }), poll, mode: vi.fn(), update: vi.fn() })
  stop()
  source.dispatchEvent(new Event('error'))
  await vi.advanceTimersByTimeAsync(4000)
  expect(close).toHaveBeenCalledOnce()
  expect(poll).not.toHaveBeenCalled()
})

it('delivers custody and charge events without moving the milestone cursor', async () => {
  const source = Object.assign(new EventTarget(), { close: vi.fn() })
  const custody = vi.fn()
  const charge = vi.fn()
  const update = vi.fn()
  const poll = vi.fn().mockResolvedValue(batch())
  const stop = startProgressSync({ url: '/stream', cursor: 4, source: () => source, custody, charge, poll, update, mode: vi.fn() })
  source.dispatchEvent(new MessageEvent('CUSTODY_EVENT', { data: JSON.stringify({ payload: { item: { id: 22 } } }) }))
  source.dispatchEvent(new MessageEvent('EXTRA_CHARGE_EVENT', { data: JSON.stringify({ payload: { charge: { id: 31 } } }) }))
  expect(custody).toHaveBeenCalledWith({ id: 22 })
  expect(charge).toHaveBeenCalledWith({ id: 31 })
  expect(update).not.toHaveBeenCalled()
  source.dispatchEvent(new Event('error'))
  await vi.advanceTimersByTimeAsync(0)
  expect(poll).toHaveBeenCalledWith(4)
  stop()
})
