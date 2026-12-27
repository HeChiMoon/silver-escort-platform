export type CustodyItemType = 'MEDICAL_INSURANCE_CARD' | 'ID_CARD' | 'MEDICAL_RECORD' | 'PATHOLOGY_SLIDE' | 'IMAGING_FILM'
export type CustodyItemStatus = 'PENDING_HANDOVER' | 'IN_CUSTODY' | 'RETURNED'
export type CustodyChainAction = 'CREATED' | 'HANDOVER_CODE_ISSUED' | 'HANDOVER_CONFIRMED' | 'RETURN_CODE_ISSUED' | 'RETURN_CONFIRMED'

export interface CustodyItem {
  id: number
  orderId: number
  itemType: CustodyItemType
  itemName: string
  description: string | null
  status: CustodyItemStatus
  handoverCode: string | null
  handoverCodeExpiresAt: string | null
  handoverPhotoUrl: string | null
  handoverPhotoSha256: string | null
  handoverConfirmedAt: string | null
  handoverConfirmedBy: number | null
  returnCode: string | null
  returnCodeExpiresAt: string | null
  returnPhotoUrl: string | null
  returnPhotoSha256: string | null
  returnConfirmedAt: string | null
  returnConfirmedBy: number | null
  version: number
  createdAt: string
  updatedAt: string
}

export interface CustodyChainBlock {
  id: number
  orderId: number
  itemId: number
  seqNo: number
  action: CustodyChainAction
  actorUserId: number
  photoSha256: string | null
  payloadSummary: string | null
  prevHash: string
  currentHash: string
  recordedAtMs: number
  createdAt: string
}

export interface CustodyChainVerification {
  orderId: number
  valid: boolean
  totalBlocks: number
  brokenSeqNo: number | null
  reason: string | null
  blocks: CustodyChainBlock[]
}
