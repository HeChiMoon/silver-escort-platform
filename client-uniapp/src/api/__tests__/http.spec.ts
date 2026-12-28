import { beforeEach, describe, expect, it, vi } from 'vitest'

describe('protected resource URLs', () => {
  let http: typeof import('../http')
  let request: any

  beforeEach(async () => {
    vi.resetModules()
    request = vi.fn((options: { success: (result: unknown) => void }) => options.success({ data: { code: 0, data: { ticket: 'ticket-123', expiresInSeconds: 30 } }, statusCode: 200 }))
    vi.stubGlobal('uni', {
      getStorageSync: (key: string) => key === 'silver.session' ? undefined : '',
      removeStorageSync: vi.fn(),
      setStorageSync: vi.fn(),
      getSystemInfoSync: () => ({ uniPlatform: 'h5' }),
      request,
    })
    http = await import('../http')
    const { pinia, useSession } = await import('../../stores/session')
    useSession(pinia).token = 'access-token'
    http.clearResourceTicketCache()
  })

  it('keeps protected photo and stream URLs relative on H5 without an origin', async () => {
    await expect(http.resolveProtectedPhoto('/api/v1/files/abc.png')).resolves.toBe('/api/v1/files/abc.png?ticket=ticket-123')
    await expect(http.resolveStreamUrl(6)).resolves.toBe('/api/v1/orders/6/stream?ticket=ticket-123')
    expect(request).toHaveBeenCalledTimes(2)
  })

  it('rejects traversal names before issuing a FILE ticket', async () => {
    await expect(http.resolveProtectedPhoto('/api/v1/files/..')).resolves.toBe('')
    expect(request).not.toHaveBeenCalled()
  })
})
