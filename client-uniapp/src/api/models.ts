export type Role = 'FAMILY' | 'ESCORT' | 'ADMIN'
export type MobileRole = Exclude<Role, 'ADMIN'>
export type AuditStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'BLACKLISTED'
export type OrderStatus = 'PENDING' | 'ACCEPTED' | 'ARRIVED' | 'IN_SERVICE' | 'COMPLETED' | 'CANCELLED' | 'DISPUTED'
export type PackageType = 'HALF_DAY' | 'FULL_DAY' | 'EXAM_ESCORT' | 'REPORT_PICKUP'
export type MilestoneType = 'ARRIVED' | 'ELDER_MET' | 'REGISTERED' | 'EXAM_ASSIST' | 'PHARMACY_DONE' | 'ESCORT_FINISHED'
export type CustodyType = 'MEDICAL_INSURANCE_CARD' | 'ID_CARD' | 'MEDICAL_RECORD' | 'PATHOLOGY_SLIDE' | 'IMAGING_FILM'
export type CustodyStatus = 'PENDING_HANDOVER' | 'IN_CUSTODY' | 'RETURNED'
export type ChargeStatus = 'PENDING' | 'APPROVED' | 'REJECTED'
export type Nil<T> = T | null

export interface PageResult<T> { records: T[]; total: number; page: number; size: number; pages: number }
export interface UserProfile {
  userId: number; username: string; displayName: string; phoneMasked: Nil<string>; role: Role
  enabled: boolean; escortAuditStatus: Nil<AuditStatus>
}
export interface AuthToken { accessToken: string; tokenType: string; expiresInSeconds: number; user: UserProfile }
export interface ElderInput {
  name: string; age: number; phone: string; emergencyContactName: string; emergencyContactPhone: string
  careTags: string; mobilityNote: string
}
export interface Elder extends Omit<ElderInput, 'careTags' | 'mobilityNote'> {
  id: number; familyUserId: number; phoneMasked: string; careTags: Nil<string>; mobilityNote: Nil<string>
  createdAt: string; updatedAt: string
}
export interface EscortInput {
  realName: string; idCardNo: string; certificateNo: string; certificatePhotoUrl: string; serviceArea: string
}
export interface EscortProfile extends Omit<EscortInput, 'idCardNo' | 'certificatePhotoUrl'> {
  id: number; userId: number; username: string; displayName: string; phoneMasked: Nil<string>; idCardMasked: string
  certificatePhotoUrl: Nil<string>; auditStatus: AuditStatus; auditRemark: Nil<string>; auditedBy: Nil<number>
  auditedAt: Nil<string>; completedOrders: number; ratingAvg: number; ratingCount: number; createdAt: string; updatedAt: string
}
export interface CreateOrder {
  elderId: number; hospitalName: string; hospitalCampus: string; departmentName: string; packageType: PackageType
  appointmentTime: string; serviceNote: string
}
export interface HallOrder {
  orderId: number; orderNo: string; hospitalName: string; hospitalCampus: Nil<string>; departmentName: Nil<string>
  packageType: PackageType; packageDisplayName: string; baseAmount: number; appointmentTime: string; serviceNote: Nil<string>
  status: OrderStatus; version: number; elderPhoneMasked: Nil<string>; elderAge: Nil<number>; careTags: Nil<string>
  mobilityNote: Nil<string>; createdAt: string
}
export interface OrderSummary extends Omit<HallOrder, 'serviceNote' | 'elderAge' | 'careTags' | 'mobilityNote'> {
  familyUserId: number; elderId: number; elderName: Nil<string>; escortUserId: Nil<number>; escortDisplayName: Nil<string>
  extraAmount: number; totalAmount: number; ratingScore: Nil<number>; updatedAt: string
}
export interface OrderDetail extends OrderSummary {
  familyDisplayName: Nil<string>; elderAge: Nil<number>; elderPhone: Nil<string>; emergencyContactName: Nil<string>
  emergencyContactPhone: Nil<string>; careTags: Nil<string>; mobilityNote: Nil<string>; escortPhoneMasked: Nil<string>
  escortRatingAvg: Nil<number>; escortCompletedOrders: Nil<number>; serviceNote: Nil<string>; acceptedAt: Nil<string>
  arrivedAt: Nil<string>; startedAt: Nil<string>; completedAt: Nil<string>; cancelledAt: Nil<string>; cancelReason: Nil<string>
  ratingComment: Nil<string>; ratedAt: Nil<string>; disputeReason: Nil<string>; disputeResolution: Nil<string>; milestones: Milestone[]
}
export interface Milestone {
  id: number; orderId: number; milestoneType: MilestoneType; actorUserId: number; actorDisplayName: Nil<string>
  photoUrl: Nil<string>; photoSha256: Nil<string>; remark: Nil<string>; occurredAt: string; createdAt: string
}
export interface IncrementalMilestones {
  orderId: number; orderStatus: OrderStatus; latestMilestoneId: number; hasMore: boolean; milestones: Milestone[]
}
export interface Upload { fileName: string; url: string; sha256: string; contentType: string; size: number }
export interface PhotoEvidence { photoUrl?: string; photoSha256?: string }
export type ResourceType = 'ORDER_STREAM' | 'FILE' | 'EVIDENCE_PDF'
export interface ResourceTicket { ticket: string; resourceType: ResourceType; resourceId: string; expiresInSeconds: number }
export type OrderMessageType = 'CHECKLIST' | 'MEETUP' | 'TEXT'
export interface OrderMessage { id: number; orderId: number; senderUserId: number; senderDisplayName?: string; messageType: OrderMessageType; content: string; createdAt: string }
export interface OrderMessagePage { orderId: number; latestMessageId: number; messages: OrderMessage[] }
export interface DisputeEvidence { id: number; orderId: number; photoUrl: string; photoSha256?: string; caption?: string; createdAt: string }
export interface CustodyItem {
  id: number; orderId: number; itemType: CustodyType; itemName: string; description: Nil<string>; status: CustodyStatus
  handoverCode: Nil<string>; handoverCodeExpiresAt: Nil<string>; handoverPhotoUrl: Nil<string>; handoverPhotoSha256: Nil<string>
  handoverConfirmedAt: Nil<string>; handoverConfirmedBy: Nil<number>; returnCode: Nil<string>; returnCodeExpiresAt: Nil<string>
  returnPhotoUrl: Nil<string>; returnPhotoSha256: Nil<string>; returnConfirmedAt: Nil<string>; returnConfirmedBy: Nil<number>
  version: number; createdAt: string; updatedAt: string
}
export interface ChainBlock {
  id: number; orderId: number; itemId: number; seqNo: number; actorUserId: number; photoSha256: Nil<string>
  action: 'CREATED' | 'HANDOVER_CODE_ISSUED' | 'HANDOVER_CONFIRMED' | 'RETURN_CODE_ISSUED' | 'RETURN_CONFIRMED'
  payloadSummary: Nil<string>; prevHash: string; currentHash: string; recordedAtMs: number; createdAt: string
}
export interface ChainResult {
  orderId: number; valid: boolean; totalBlocks: number; brokenSeqNo: Nil<number>; reason: Nil<string>; blocks: ChainBlock[]
}
export interface ExtraCharge {
  id: number; orderId: number; requestedBy: number; reason: string; amount: number; evidencePhotoUrl: Nil<string>
  status: ChargeStatus; reviewedBy: Nil<number>; reviewRemark: Nil<string>; reviewedAt: Nil<string>
  version: number; createdAt: string; updatedAt: string
}
