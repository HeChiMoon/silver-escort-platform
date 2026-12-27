let sequence = 0

export function createIdempotencyKey() {
  const suffix = typeof globalThis !== 'undefined' && typeof globalThis.crypto?.randomUUID === 'function'
    ? globalThis.crypto.randomUUID()
    : `${Math.random().toString(36).slice(2)}-${(++sequence).toString(36)}`
  return `order-${Date.now().toString(36)}-${suffix}`
}

export function orderAttempt(payload: object, previous?: { signature: string; key: string }) {
  const signature = JSON.stringify(payload)
  return previous?.signature === signature ? previous : { signature, key: createIdempotencyKey() }
}
