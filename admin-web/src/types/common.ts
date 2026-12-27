export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  traceId: string
  timestamp: number
}

export interface PageResponse<T> {
  records: T[]
  total: number
  page: number
  size: number
  pages: number
}

export interface PageQuery {
  page: number
  size: number
}

export type UserRole = 'FAMILY' | 'ESCORT' | 'ADMIN'
export type EscortAuditStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'BLACKLISTED'
export type OrderStatus = 'PENDING' | 'ACCEPTED' | 'ARRIVED' | 'IN_SERVICE' | 'COMPLETED' | 'CANCELLED' | 'DISPUTED'
export type MilestoneType = 'ARRIVED' | 'ELDER_MET' | 'REGISTERED' | 'EXAM_ASSIST' | 'PHARMACY_DONE' | 'ESCORT_FINISHED'
export type PackageType = 'HALF_DAY' | 'FULL_DAY' | 'EXAM_ESCORT' | 'REPORT_PICKUP'
export type ExtraChargeStatus = 'PENDING' | 'APPROVED' | 'REJECTED'
export type AlertStatus = 'OPEN' | 'HANDLED' | 'DISMISSED'
export type AlertType = 'LATE_ARRIVAL' | 'MILESTONE_STAGNANT' | 'UNRETURNED_CUSTODY'
