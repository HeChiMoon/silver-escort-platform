import { afterEach, describe, expect, it, vi } from 'vitest'
import { evidencePdfTicketUrl, extractManagedFileName, fileTicketUrl, orderStreamTicketUrl } from '../authenticated-url'

describe('resource ticket URLs', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('accepts only same-origin single-segment managed file paths', () => {
    vi.stubGlobal('window', { location: { origin: 'https://admin.test' } })
    expect(extractManagedFileName('/api/v1/files/a.png')).toBe('a.png')
    expect(extractManagedFileName('https://admin.test/api/v1/files/a.png')).toBe('a.png')
    expect(extractManagedFileName('https://elsewhere.test/api/v1/files/a.png')).toBeNull()
    expect(extractManagedFileName('/api/v1/files/a/b.png')).toBeNull()
    expect(extractManagedFileName('/api/v1/files/a%2fb.png')).toBeNull()
    expect(extractManagedFileName('/api/v1/files/a%5cb.png')).toBeNull()
    expect(extractManagedFileName('/api/v1/files/..')).toBeNull()
    expect(extractManagedFileName('/api/v1/files/a..b.png')).toBeNull()
  })

  it('creates ticket-only URLs without legacy token parameters', () => {
    expect(fileTicketUrl('a.png', 'ticket-1')).toBe('/api/v1/files/a.png?ticket=ticket-1')
    expect(orderStreamTicketUrl(42, 'ticket-2')).toBe('/api/v1/orders/42/stream?ticket=ticket-2')
    expect(evidencePdfTicketUrl(43, 'ticket-3')).toBe('/api/v1/orders/43/evidence-report.pdf?ticket=ticket-3')
    expect(`${fileTicketUrl('a.png', 't')}${orderStreamTicketUrl(1, 't')}`).not.toContain('?' + 'token=')
  })
})
