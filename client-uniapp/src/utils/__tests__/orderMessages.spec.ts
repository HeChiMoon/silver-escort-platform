import { describe, expect, it } from 'vitest'
import { orderMessageTemplates } from '../orderMessages'

describe('order message quick replies', () => {
  it('uses natural Chinese quick-reply labels and text', () => {
    expect(orderMessageTemplates).toEqual([
      { type: 'CHECKLIST', label: '行前清单', text: '请带好医保卡、身份证及既往检查片子' },
      { type: 'CHECKLIST', label: '空腹提醒', text: '明日需空腹抽血、请勿进食' },
      { type: 'MEETUP', label: '集合点位', text: '我已在门诊大厅西侧电梯口等候、穿青色陪诊马甲' },
    ])
  })
})
