import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { issueResourceTicket } from '../../api/admin'
import { clearTicketCache, fileTicket } from '../ticket-cache'

vi.mock('../../api/admin', () => ({ issueResourceTicket: vi.fn() }))

describe('file ticket cache', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-28T00:00:00Z'))
    vi.mocked(issueResourceTicket).mockReset()
    clearTicketCache()
  })
  afterEach(() => {
    clearTicketCache()
    vi.useRealTimers()
  })

  it('reuses a ticket until expiresInSeconds minus fifteen seconds', async () => {
    vi.mocked(issueResourceTicket).mockResolvedValue({ ticket: 'one', resourceType: 'FILE', resourceId: 'a.png', expiresInSeconds: 40 })
    expect(await fileTicket('a.png', 'session-a')).toBe('one')
    vi.setSystemTime(Date.now() + 24_000)
    expect(await fileTicket('a.png', 'session-a')).toBe('one')
    expect(issueResourceTicket).toHaveBeenCalledTimes(1)
    vi.setSystemTime(Date.now() + 2_000)
    vi.mocked(issueResourceTicket).mockResolvedValue({ ticket: 'two', resourceType: 'FILE', resourceId: 'a.png', expiresInSeconds: 40 })
    expect(await fileTicket('a.png', 'session-a')).toBe('two')
  })

  it('invalidates entries when the session token changes', async () => {
    vi.mocked(issueResourceTicket)
      .mockResolvedValueOnce({ ticket: 'one', resourceType: 'FILE', resourceId: 'a.png', expiresInSeconds: 40 })
      .mockResolvedValueOnce({ ticket: 'two', resourceType: 'FILE', resourceId: 'a.png', expiresInSeconds: 40 })
    expect(await fileTicket('a.png', 'session-a')).toBe('one')
    expect(await fileTicket('a.png', 'session-b')).toBe('two')
    expect(issueResourceTicket).toHaveBeenCalledTimes(2)
  })
})
