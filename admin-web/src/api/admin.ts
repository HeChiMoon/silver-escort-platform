import type { AlertStatus, AlertType, EscortAuditStatus, PageQuery, PageResponse } from '../types/common'
import type {
  AuditLog, AuthTokenResponse, DashboardSummary, EscortAuditRequest, EscortProfile, HandleAlertRequest,
  LoginRequest, OrderAlert, PatrolSummary,
} from '../types/admin'
import { get, post } from './client'

export interface ResourceTicketResponse {
  ticket: string
  resourceType: 'ORDER_STREAM' | 'FILE' | 'EVIDENCE_PDF'
  resourceId: string
  expiresInSeconds: number
}

export const login = (data: LoginRequest) => post<AuthTokenResponse>('/auth/login', data)
export const issueResourceTicket = (resourceType: ResourceTicketResponse['resourceType'], resourceId: string) =>
  post<ResourceTicketResponse>('/auth/resource-tickets', { resourceType, resourceId })
export const dashboardSummary = (signal?: AbortSignal) => get<DashboardSummary>('/admin/dashboard/summary', undefined, signal)
export const runPatrol = () => post<PatrolSummary>('/admin/patrol/run')

export const listEscorts = (query: PageQuery & { auditStatus?: EscortAuditStatus }, signal?: AbortSignal) =>
  get<PageResponse<EscortProfile>>('/admin/escorts', query, signal)

export const auditEscort = (profileId: number, data: EscortAuditRequest) =>
  post<EscortProfile>(`/admin/escorts/${profileId}/audit`, data)

export const listAlerts = (query: PageQuery & { status?: AlertStatus; alertType?: AlertType }, signal?: AbortSignal) =>
  get<PageResponse<OrderAlert>>('/admin/alerts', query, signal)

export const handleAlert = (alertId: number, data: HandleAlertRequest) =>
  post<OrderAlert>(`/admin/alerts/${alertId}/handle`, data)

export const listAuditLogs = (query: PageQuery & { action?: string; resourceType?: string; actorUserId?: number }, signal?: AbortSignal) =>
  get<PageResponse<AuditLog>>('/admin/audit-logs', query, signal)
