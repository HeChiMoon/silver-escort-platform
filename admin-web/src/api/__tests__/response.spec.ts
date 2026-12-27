import { AxiosError, AxiosHeaders } from 'axios'
import { describe, expect, it } from 'vitest'
import { normalizeApiError, unwrapResponse } from '../response'

const envelope = { code: 0, message: '成功', data: { total: 3 }, traceId: 'trace-demo', timestamp: 1 }

describe('API responses', () => {
  it('unwraps successful pages and null payloads', () => {
    expect(unwrapResponse(envelope)).toEqual({ total: 3 })
    expect(unwrapResponse({ ...envelope, data: null })).toBeNull()
  })

  it('rejects business errors and malformed payloads', () => {
    expect(() => unwrapResponse({ ...envelope, code: 1001, message: '操作失败', data: null }))
      .toThrow(expect.objectContaining({ code: 1001, traceId: 'trace-demo', message: '操作失败' }))
    expect(() => unwrapResponse('<html>')).toThrow('服务器响应格式不正确')
  })

  it('preserves the HTTP status, business code and trace on Axios errors', () => {
    const config = { headers: new AxiosHeaders() }
    const error = new AxiosError('failed', 'ERR_BAD_REQUEST', config, undefined, {
      status: 403, statusText: 'Forbidden', headers: {}, config,
      data: { ...envelope, code: 1003, message: '无权访问', data: null },
    })
    expect(normalizeApiError(error)).toMatchObject({ status: 403, code: 1003, traceId: 'trace-demo', message: '无权访问' })
    expect(normalizeApiError(new AxiosError('Network Error', 'ERR_NETWORK')).message).toBe('无法连接服务，请检查网络后重试')
  })
})
