export function extractManagedFileName(rawUrl: string): string | null {
  try {
    const url = new URL(rawUrl, window.location.origin)
    if (url.origin !== window.location.origin || !/^\/api\/v1\/files\/[^/]+$/.test(url.pathname)) return null
    const rawSegment = url.pathname.slice('/api/v1/files/'.length)
    if (/%(?:2f|5c)/i.test(rawSegment)) return null
    const fileName = decodeURIComponent(rawSegment)
    if (!fileName || fileName === '.' || fileName.includes('..') || fileName.includes('/') || fileName.includes('\\')) return null
    return fileName
  } catch {
    return null
  }
}

export function fileTicketUrl(fileName: string, ticket: string): string {
  return `/api/v1/files/${encodeURIComponent(fileName)}?${new URLSearchParams({ ticket })}`
}

export function orderStreamTicketUrl(orderId: number, ticket: string): string {
  return `/api/v1/orders/${orderId}/stream?${new URLSearchParams({ ticket })}`
}

export function evidencePdfTicketUrl(orderId: number, ticket: string): string {
  return `/api/v1/orders/${orderId}/evidence-report.pdf?${new URLSearchParams({ ticket })}`
}
