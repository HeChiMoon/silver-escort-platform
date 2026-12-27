import type { AuditStatus, CustodyStatus, CustodyType, MilestoneType, OrderStatus, PackageType } from '../api/models'

export const compliance = '非临床就诊协助与物件存证，不提供医学诊断或代挂号'
export const careTags = ['轮椅', '听力弱', '杭州方言', '需搀扶', '行动缓慢']
export const hospitals = [
  { label: '浙一庆春', hospitalName: '浙大一院庆春院区', hospitalCampus: '庆春院区' },
  { label: '浙二解放路', hospitalName: '浙大二院解放路院区', hospitalCampus: '解放路院区' },
  { label: '邵逸夫庆春', hospitalName: '邵逸夫医院庆春院区', hospitalCampus: '庆春院区' },
  { label: '省人医朝晖', hospitalName: '浙江省人民医院朝晖院区', hospitalCampus: '朝晖院区' },
]
export const packages: { type: PackageType; label: string; price: number }[] = [
  { type: 'HALF_DAY', label: '半日陪诊', price: 199 }, { type: 'FULL_DAY', label: '全日陪诊', price: 369 },
  { type: 'EXAM_ESCORT', label: '检查陪同', price: 159 }, { type: 'REPORT_PICKUP', label: '代取报告', price: 99 },
]
export const orderLabel: Record<OrderStatus, string> = {
  PENDING: '待接单', ACCEPTED: '已接单', ARRIVED: '已到院', IN_SERVICE: '服务中',
  COMPLETED: '已完成', CANCELLED: '已取消', DISPUTED: '纠纷中',
}
export const auditLabel: Record<AuditStatus, string> = { PENDING: '审核中', APPROVED: '已通过', REJECTED: '未通过', BLACKLISTED: '已列入黑名单' }
export const milestoneLabel: Record<MilestoneType, string> = {
  ARRIVED: '到院签到', ELDER_MET: '接到老人', REGISTERED: '就诊登记协助', EXAM_ASSIST: '检查陪同',
  PHARMACY_DONE: '取药协助', ESCORT_FINISHED: '陪诊服务结束',
}
export const custodyLabel: Record<CustodyType, string> = {
  MEDICAL_INSURANCE_CARD: '医保卡', ID_CARD: '身份证', MEDICAL_RECORD: '病历', PATHOLOGY_SLIDE: '病理切片', IMAGING_FILM: '影像胶片',
}
export const custodyStatus: Record<CustodyStatus, string> = { PENDING_HANDOVER: '待交接', IN_CUSTODY: '托管中', RETURNED: '已归还' }
export const activeOrder = (status: OrderStatus) => status === 'ACCEPTED' || status === 'ARRIVED' || status === 'IN_SERVICE'
export const money = (value: number) => `¥${Number(value).toFixed(2)}`
export const dateTime = (value?: string | null) => value ? value.replace('T', ' ').slice(0, 16) : '—'

export function milestep(status: OrderStatus, recorded: MilestoneType[]): MilestoneType[] {
  if (status === 'ACCEPTED' && !recorded.includes('ARRIVED')) return ['ARRIVED']
  if (status === 'ARRIVED' && !recorded.includes('ELDER_MET')) return ['ELDER_MET']
  if (status !== 'IN_SERVICE' || !recorded.includes('ELDER_MET')) return []
  const optional: MilestoneType[] = ['REGISTERED', 'EXAM_ASSIST', 'PHARMACY_DONE', 'ESCORT_FINISHED']
  const latest = optional.reduce((index, value, position) => recorded.includes(value) ? position : index, -1)
  return optional.slice(latest + 1)
}
