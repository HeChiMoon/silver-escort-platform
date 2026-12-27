const moneyFormatter = new Intl.NumberFormat('zh-CN', { style: 'currency', currency: 'CNY' })

export const money = (amount?: number | null) => amount == null ? '—' : moneyFormatter.format(amount)
export const dateTime = (value?: string | null) => value ? value.replace('T', ' ').slice(0, 19) : '—'

export function parseOrderId(value: unknown): number | null {
  if (typeof value !== 'string' || !/^[0-9]+$/.test(value.trim())) return null
  const id = Number(value.trim())
  return Number.isSafeInteger(id) && id > 0 ? id : null
}
