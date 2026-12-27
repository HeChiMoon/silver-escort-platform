import type { AlertStatus, AlertType, EscortAuditStatus, OrderStatus, UserRole } from './common'

export interface LoginRequest {
  username: string
  password: string
}

export interface UserProfile {
  userId: number
  username: string
  displayName: string | null
  phoneMasked: string | null
  role: UserRole
  enabled: boolean
  escortAuditStatus: EscortAuditStatus | null
}

export interface AuthTokenResponse {
  accessToken: string
  tokenType: string
  expiresInSeconds: number
  user: UserProfile
}

export interface EscortProfile {
  id: number
  userId: number
  username: string
  displayName: string | null
  phoneMasked: string | null
  realName: string
  idCardMasked: string
  certificateNo: string
  certificatePhotoUrl: string | null
  serviceArea: string | null
  auditStatus: EscortAuditStatus
  auditRemark: string | null
  auditedBy: number | null
  auditedAt: string | null
  completedOrders: number
  ratingAvg: number | null
  ratingCount: number
  createdAt: string
  updatedAt: string
}

export interface EscortAuditRequest {
  auditStatus: Exclude<EscortAuditStatus, 'PENDING'>
  auditRemark?: string
}

export interface DashboardSummary {
  escortCountsByAuditStatus: Partial<Record<EscortAuditStatus, number>>
  totalEscorts: number
  orderCountsByStatus: Partial<Record<OrderStatus, number>>
  totalOrders: number
  openAlertsCount: number
  unreturnedCustodyCount: number
  hospitalOrderCounts: { hospitalName: string; orderCount: number }[]
}

export interface PatrolSummary {
  lateArrivalCreated: number
  milestoneStagnantCreated: number
  unreturnedCustodyCreated: number
  totalCreated: number
  lateArrivalScanned: number
  milestoneStagnantScanned: number
  unreturnedCustodyScanned: number
  executedAt: string
}

export interface OrderAlert {
  id: number
  orderId: number
  alertType: AlertType
  alertKey: string
  severity: string
  message: string
  status: AlertStatus
  handledBy: number | null
  handledNote: string | null
  handledAt: string | null
  createdAt: string
  updatedAt: string
}

export interface HandleAlertRequest {
  status: Exclude<AlertStatus, 'OPEN'>
  handledNote?: string
}

export interface AuditLog {
  id: number
  traceId: string | null
  actorUserId: number | null
  actorRole: string | null
  action: string
  resourceType: string
  resourceId: string | null
  detail: string | null
  clientIp: string | null
  createdAt: string
}
