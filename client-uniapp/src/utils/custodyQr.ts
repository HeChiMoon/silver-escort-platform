import qrcode from 'qrcode-generator'

export type CustodyKind = 'handover' | 'return'
export type QrMatrix = boolean[][]

export function buildCustodyQrPayload(orderId: number, itemId: number, kind: CustodyKind, code: string) {
  return `sep:custody:v1:${orderId}:${itemId}:${kind}:${code}`
}

export function parseCustodyQrPayload(raw: string, expectedOrderId: number, expectedItemId: number, expectedKind: CustodyKind): { ok: true; code: string } | { ok: false; message: string } {
  const value = raw.trim()
  if (/^\d{6}$/.test(value)) return { ok: true, code: value }
  const parts = value.split(':')
  if (parts.length !== 7 || parts[0] !== 'sep' || parts[1] !== 'custody' || parts[2] !== 'v1') return { ok: false, message: '二维码格式无效' }
  if (parts[3] !== String(expectedOrderId)) return { ok: false, message: '订单编号不匹配' }
  if (parts[4] !== String(expectedItemId)) return { ok: false, message: '物件编号不匹配' }
  if (parts[5] !== expectedKind) return { ok: false, message: `物件类型不匹配，应为${expectedKind === 'handover' ? '交接' : '归还'}` }
  if (!/^\d{6}$/.test(parts[6])) return { ok: false, message: '核销码必须是 6 位数字' }
  return { ok: true, code: parts[6] }
}

export function custodyQrMatrix(payload: string): QrMatrix {
  const qr = qrcode(4, 'M')
  qr.addData(payload)
  qr.make()
  const size = qr.getModuleCount()
  return Array.from({ length: size }, (_, row) => Array.from({ length: size }, (_, column) => qr.isDark(row, column)))
}
