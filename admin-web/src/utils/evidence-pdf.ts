import { issueResourceTicket } from '../api/admin'
import { ApiError } from '../api/response'
import { evidencePdfTicketUrl } from './authenticated-url'

export async function downloadEvidencePdf(orderId: number): Promise<void> {
  const issued = await issueResourceTicket('EVIDENCE_PDF', String(orderId))
  const response = await fetch(evidencePdfTicketUrl(orderId, issued.ticket), { credentials: 'same-origin' })
  if (!response.ok) {
    let body: unknown
    try { body = await response.json() } catch { body = null }
    const envelope = body as { code?: number; message?: string; traceId?: string } | null
    throw new ApiError(envelope?.message || `PDF 导出失败（HTTP ${response.status}）`, envelope?.code, envelope?.traceId, response.status)
  }
  const href = URL.createObjectURL(await response.blob())
  const link = document.createElement('a')
  link.href = href
  link.download = `escort-evidence-${orderId}.pdf`
  document.body.appendChild(link)
  link.click()
  link.remove()
  window.setTimeout(() => URL.revokeObjectURL(href), 1000)
}
