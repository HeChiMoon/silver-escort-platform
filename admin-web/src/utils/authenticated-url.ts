export function authenticatedImageUrl(path: string | null | undefined, token: string): string | undefined {
  if (!path || !token) return undefined
  try {
    const url = new URL(path, window.location.origin)
    if (url.origin !== window.location.origin || !/^\/api\/v1\/files\/[^/]+$/.test(url.pathname)) return undefined
    if (/%(?:2f|5c)/i.test(url.pathname)) return undefined
    url.searchParams.set('token', token)
    return `${url.pathname}${url.search}`
  } catch {
    return undefined
  }
}

export function orderStreamUrl(orderId: number, token: string): string {
  return `/api/v1/orders/${orderId}/stream?${new URLSearchParams({ token })}`
}
