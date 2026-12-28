import { beforeEach, describe, expect, it, vi } from 'vitest'
import { resetElderModeForTest, useElderMode } from '../../stores/elderMode'

const storage = new Map<string, unknown>()

beforeEach(() => {
  storage.clear()
  resetElderModeForTest()
  vi.stubGlobal('uni', {
    getStorageSync: (key: string) => storage.get(key),
    setStorageSync: (key: string, value: unknown) => storage.set(key, value),
  })
})

describe('elder mode', () => {
  it('defaults to false and toggles reactive boolean cleanly', () => {
    const mode = useElderMode()
    expect(mode.enabled).toBe(false)
    mode.toggle()
    expect(mode.enabled).toBe(true)
    expect(storage.get('silver.elderMode')).toBe(true)
  })

  it('loads and persists the care mode preference', () => {
    storage.set('silver.elderMode', true)
    const mode = useElderMode()
    expect(mode.enabled).toBe(true)
    mode.toggle()
    expect(mode.enabled).toBe(false)
    expect(storage.get('silver.elderMode')).toBe(false)
  })
})
