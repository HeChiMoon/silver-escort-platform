import { describe, expect, it } from 'vitest'
import { ApiError, unwrap } from '../envelope'
import { createIdempotencyKey, orderAttempt } from '../idempotency'
import { hospitals, milestep, packages } from '../catalog'

describe('API envelope', () => {
  it('unwraps only application code zero and accepts null data', () => {
    expect(unwrap({ code: 0, message: 'OK', data: null, traceId: 't', timestamp: 1 }, 200)).toBeNull()
    expect(() => unwrap({ code: 0, data: {} }, 500)).toThrow(ApiError)
    expect(() => unwrap('<html>', 200)).toThrow(ApiError)
  })

  it.each([
    [40902, '已被其他陪诊员'], [40302, '未通过审核'], [40303, '黑名单'],
    [40904, '未归还'], [40906, '无效或已过期'],
  ])('maps %s with its trace ID', (code, phrase) => {
    try {
      unwrap({ code, message: 'conflict', data: null, traceId: 'trace', timestamp: 1 }, 409)
      expect.unreachable()
    } catch (error) {
      expect(error).toMatchObject({ code, traceId: 'trace', message: expect.stringContaining(phrase) })
    }
  })
})

it('produces bounded header-safe keys and reuses them for retries of the same payload', () => {
  const keys = Array.from({ length: 50 }, () => createIdempotencyKey())
  expect(new Set(keys).size).toBe(50)
  expect(keys.every(key => /^[a-z0-9-]{1,64}$/.test(key))).toBe(true)
  const first = orderAttempt({ elderId: 1 })
  expect(orderAttempt({ elderId: 1 }, first)).toBe(first)
  expect(orderAttempt({ elderId: 2 }, first).key).not.toBe(first.key)
})

it('matches Hangzhou demo campuses and package prices', () => {
  expect(hospitals.map(item => item.hospitalCampus)).toEqual(['庆春院区', '解放路院区', '庆春院区', '朝晖院区'])
  expect(packages.map(item => item.price)).toEqual([199, 369, 159, 99])
})

it('allows ordered optional milestones without repeats or backwards steps', () => {
  expect(milestep('ACCEPTED', [])).toEqual(['ARRIVED'])
  expect(milestep('ARRIVED', ['ARRIVED'])).toEqual(['ELDER_MET'])
  expect(milestep('IN_SERVICE', ['ARRIVED', 'ELDER_MET', 'EXAM_ASSIST'])).toEqual(['PHARMACY_DONE', 'ESCORT_FINISHED'])
  expect(milestep('IN_SERVICE', ['ELDER_MET', 'ESCORT_FINISHED'])).toEqual([])
  expect(milestep('DISPUTED', ['ELDER_MET'])).toEqual([])
})
