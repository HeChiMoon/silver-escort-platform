import type { AlertStatus, AlertType, EscortAuditStatus, ExtraChargeStatus, MilestoneType, OrderStatus, UserRole } from '../types/common'
import type { CustodyChainAction, CustodyItemStatus, CustodyItemType } from '../types/custody'

export const escortStatuses: Record<EscortAuditStatus, string> = {
  PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回', BLACKLISTED: '已拉黑',
}

export const orderStatuses: Record<OrderStatus, string> = {
  PENDING: '待接单', ACCEPTED: '已接单', ARRIVED: '已到院', IN_SERVICE: '服务中',
  COMPLETED: '已完成', CANCELLED: '已取消', DISPUTED: '待仲裁',
}

export const alertStatuses: Record<AlertStatus, string> = { OPEN: '待处理', HANDLED: '已处理', DISMISSED: '已忽略' }
export const alertTypes: Record<AlertType, string> = { LATE_ARRIVAL: '到院超时', MILESTONE_STAGNANT: '履约停滞', UNRETURNED_CUSTODY: '物件未归还' }
export const milestoneTypes: Record<MilestoneType, string> = {
  ARRIVED: '到院签到', ELDER_MET: '已接到老人', REGISTERED: '登记完成', EXAM_ASSIST: '检查陪同',
  PHARMACY_DONE: '取药完成', ESCORT_FINISHED: '陪诊结束',
}
export const custodyActions: Record<CustodyChainAction, string> = {
  CREATED: '物件登记', HANDOVER_CODE_ISSUED: '发放交接码', HANDOVER_CONFIRMED: '交接确认',
  RETURN_CODE_ISSUED: '发放归还码', RETURN_CONFIRMED: '归还确认',
}
export const custodyStatuses: Record<CustodyItemStatus, string> = {
  PENDING_HANDOVER: '待交接', IN_CUSTODY: '托管中', RETURNED: '已归还',
}
export const custodyTypes: Record<CustodyItemType, string> = {
  MEDICAL_INSURANCE_CARD: '医保卡', ID_CARD: '身份证', MEDICAL_RECORD: '病历', PATHOLOGY_SLIDE: '病理切片', IMAGING_FILM: '影像胶片',
}
export const chargeStatuses: Record<ExtraChargeStatus, string> = { PENDING: '待确认', APPROVED: '已同意', REJECTED: '已拒绝' }
export const roleLabels: Record<UserRole, string> = { FAMILY: '家属', ESCORT: '陪诊员', ADMIN: '管理员' }
export const severityLabels = { WARN: '警告', HIGH: '高', CRITICAL: '紧急' }

export function enumLabel(labels: Readonly<Record<string, string>>, value?: string | null): string {
  return value ? (Object.hasOwn(labels, value) ? labels[value] : value) : '—'
}

export function statusTone(value: string): 'success' | 'warning' | 'danger' | 'info' | 'primary' {
  if (['APPROVED', 'COMPLETED', 'HANDLED', 'RETURNED'].includes(value)) return 'success'
  if (['PENDING', 'OPEN', 'PENDING_HANDOVER', 'WARN'].includes(value)) return 'warning'
  if (['DISPUTED', 'BLACKLISTED', 'REJECTED', 'HIGH', 'CRITICAL'].includes(value)) return 'danger'
  if (['ACCEPTED', 'ARRIVED', 'IN_SERVICE', 'IN_CUSTODY'].includes(value)) return 'primary'
  return 'info'
}
