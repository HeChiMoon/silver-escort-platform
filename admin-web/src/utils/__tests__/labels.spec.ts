import { describe, expect, it } from 'vitest'
import { alertStatuses, custodyActions, enumLabel, escortStatuses, orderStatuses } from '../labels'

describe('enum labels', () => {
  it('translates backend workflow statuses and actions', () => {
    expect(enumLabel(escortStatuses, 'BLACKLISTED')).toBe('已拉黑')
    expect(enumLabel(orderStatuses, 'DISPUTED')).toBe('待仲裁')
    expect(enumLabel(alertStatuses, 'DISMISSED')).toBe('已忽略')
    expect(enumLabel(custodyActions, 'RETURN_CONFIRMED')).toBe('归还确认')
  })

  it('keeps unknown enum values visible and distinguishes missing ones', () => {
    expect(enumLabel(orderStatuses, 'FUTURE_STATUS')).toBe('FUTURE_STATUS')
    expect(enumLabel(orderStatuses, 'toString')).toBe('toString')
    expect(enumLabel(orderStatuses, null)).toBe('—')
  })
})
