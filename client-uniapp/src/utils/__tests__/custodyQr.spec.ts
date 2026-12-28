import { describe, expect, it } from 'vitest'
import { buildCustodyQrPayload, custodyQrMatrix, parseCustodyQrPayload } from '../custodyQr'
describe('custody QR', () => {
  it('builds and parses a structured payload', () => {
    const value = buildCustodyQrPayload(7, 3, 'handover', '123456')
    expect(value).toBe('sep:custody:v1:7:3:handover:123456')
    expect(parseCustodyQrPayload(value, 7, 3, 'handover')).toEqual({ ok: true, code: '123456' })
  })
  it.each([['order', 8, 3, 'handover'], ['item', 7, 4, 'handover'], ['kind', 7, 3, 'return']] as const)('rejects mismatched %s', (_name, orderId, itemId, kind) => {
    const value = buildCustodyQrPayload(7, 3, 'handover', '123456')
    expect(parseCustodyQrPayload(value, orderId, itemId, kind).ok).toBe(false)
  })
  it('accepts a plain six digit fallback', () => expect(parseCustodyQrPayload('654321', 7, 3, 'return')).toEqual({ ok: true, code: '654321' }))
  it('generates a non-empty square boolean matrix', () => {
    const matrix = custodyQrMatrix('sep:custody:v1:7:3:return:123456')
    expect(matrix.length).toBeGreaterThan(0)
    expect(matrix.every(row => row.length === matrix.length && row.every(cell => typeof cell === 'boolean'))).toBe(true)
  })
})
