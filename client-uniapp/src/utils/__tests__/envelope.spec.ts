import { describe, expect, it } from 'vitest'
import { unwrap } from '../envelope'
describe('envelope error mapping', () => {
  it.each([[40103, '访问凭证无效或已过期，请刷新重试'], [42900, '请求过于频繁，请稍后重试'], [42901, '核销码连续错误次数过多，已临时锁定，请稍后重试']])('maps %s', (code, text) => {
    expect(() => unwrap({ code, message: 'backend' }, 400)).toThrow(text)
  })
})
