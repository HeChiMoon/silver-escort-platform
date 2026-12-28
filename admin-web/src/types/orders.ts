import type { ExtraChargeStatus, MilestoneType, OrderStatus, PackageType } from './common'

export interface OrderSummary {
  orderId: number
  orderNo: string
  familyUserId: number
  elderId: number
  elderName: string | null
  elderPhoneMasked: string | null
  escortUserId: number | null
  escortDisplayName: string | null
  hospitalName: string
  hospitalCampus: string | null
  departmentName: string | null
  packageType: PackageType
  packageDisplayName: string
  appointmentTime: string
  baseAmount: number
  extraAmount: number
  totalAmount: number
  status: OrderStatus
  version: number
  ratingScore: number | null
  createdAt: string
  updatedAt: string
}

export interface OrderDetail extends OrderSummary {
  familyDisplayName: string | null
  elderAge: number | null
  elderPhone: string | null
  emergencyContactName: string | null
  emergencyContactPhone: string | null
  careTags: string | null
  mobilityNote: string | null
  escortPhoneMasked: string | null
  escortRatingAvg: number | null
  escortCompletedOrders: number | null
  serviceNote: string | null
  acceptedAt: string | null
  arrivedAt: string | null
  startedAt: string | null
  completedAt: string | null
  cancelledAt: string | null
  cancelReason: string | null
  ratingComment: string | null
  ratedAt: string | null
  disputeReason: string | null
  disputeResolution: string | null
  milestones: Milestone[]
}

export interface Milestone {
  id: number
  orderId: number
  milestoneType: MilestoneType
  actorUserId: number
  actorDisplayName: string | null
  photoUrl: string | null
  photoSha256: string | null
  remark: string | null
  occurredAt: string
  createdAt: string
}

export interface ExtraCharge {
  id: number
  orderId: number
  requestedBy: number
  reason: string
  amount: number
  evidencePhotoUrl: string | null
  status: ExtraChargeStatus
  reviewedBy: number | null
  reviewRemark: string | null
  reviewedAt: string | null
  version: number
  createdAt: string
  updatedAt: string
}

export interface ArbitrateOrderRequest {
  targetStatus: 'COMPLETED' | 'CANCELLED'
  resolution: string
  forceClose: boolean
}

export interface OrderMessage {
  id: number
  orderId: number
  senderUserId: number
  senderRole: 'FAMILY' | 'ESCORT' | 'ADMIN'
  messageType: 'CHECKLIST' | 'MEETUP' | 'TEXT'
  content: string
  createdAt: string
}

export interface OrderMessagePage {
  orderId: number
  latestMessageId: number
  messages: OrderMessage[]
}

export interface OrderDisputeEvidence {
  id: number
  orderId: number
  uploaderUserId: number
  uploaderRole: 'FAMILY' | 'ESCORT' | 'ADMIN'
  photoUrl: string
  photoSha256: string
  caption: string
  createdAt: string
}

export const progressEvents = [
  'ORDER_SNAPSHOT', 'ORDER_GRABBED', 'MILESTONE_RECORDED', 'ORDER_STATUS_CHANGED',
  'ORDER_RATED', 'CUSTODY_EVENT', 'EXTRA_CHARGE_EVENT', 'ORDER_MESSAGE',
] as const

export interface OrderProgressEvent {
  orderId: number
  eventType: typeof progressEvents[number]
  payload: unknown
  publishedAt: string
}
