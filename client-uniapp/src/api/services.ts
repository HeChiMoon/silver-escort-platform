import { issueResourceTicket, request } from './http'
import type {
  AuthToken, ChainResult, CreateOrder, CustodyItem, CustodyType, Elder, ElderInput, EscortInput, EscortProfile,
  ExtraCharge, HallOrder, IncrementalMilestones, Milestone, MilestoneType, MobileRole, OrderDetail, OrderStatus,
  OrderSummary, PageResult, PhotoEvidence, UserProfile, OrderMessage, OrderMessagePage, DisputeEvidence, ResourceType,
} from './models'

const post = <T>(path: string, body?: object) => request<T>(path, { method: 'POST', body })
const publicPost = (path: string, body: object) => request<AuthToken>(`/api/v1/auth/${path}`, { method: 'POST', body, public: true })

export const authApi = {
  login: (body: { username: string; password: string }) => publicPost('login', body),
  register: (body: { username: string; password: string; displayName: string; phone: string; role: MobileRole }) => publicPost('register', body),
  wechat: (body: { code: string; displayName: string; role: MobileRole }) => publicPost('wechat-login', body),
  me: () => request<UserProfile>('/api/v1/auth/me'),
}

const elders = '/api/v1/elders'
export const elderApi = {
  list: () => request<Elder[]>(elders),
  save: (body: ElderInput, id?: number) => id
    ? request<Elder>(`${elders}/${id}`, { method: 'PUT', body }) : post<Elder>(elders, body),
  remove: (id: number) => request<null>(`${elders}/${id}`, { method: 'DELETE' }),
}

const profile = '/api/v1/escorts/profile'
export const escortApi = {
  profile: () => request<EscortProfile>(`${profile}/me`),
  submit: (body: EscortInput) => post<EscortProfile>(profile, body),
}

const orders = '/api/v1/orders'
export const orderApi = {
  list: (page: number, size: number, status?: OrderStatus) =>
    request<PageResult<OrderSummary>>(`${orders}?page=${page}&size=${size}${status ? `&status=${status}` : ''}`),
  hall: (page: number, size: number) => request<PageResult<HallOrder>>(`${orders}/hall?page=${page}&size=${size}`),
  create: (body: CreateOrder, key: string) => request<OrderDetail>(orders, { method: 'POST', body, headers: { 'Idempotency-Key': key } }),
  grab: (id: number) => post<OrderDetail>(`${orders}/${id}/grab`),
}

export function forOrder(id: number) {
  const order = `${orders}/${id}`
  const custody = `${order}/custody-items`
  const charges = `${order}/extra-charges`
  return {
    detail: () => request<OrderDetail>(order),
    incremental: (afterId: number) => request<IncrementalMilestones>(`${order}/milestones/incremental?afterId=${afterId}`),
    checkIn: (body: PhotoEvidence & { milestoneType: MilestoneType; remark: string }) => post<Milestone>(`${order}/milestones`, body),
    items: () => request<CustodyItem[]>(custody),
    registerItem: (body: { itemType: CustodyType; itemName: string; description: string; handoverPhotoUrl?: string; handoverPhotoSha256?: string }) => post<CustodyItem>(custody, body),
    reissue: (itemId: number) => post<CustodyItem>(`${custody}/${itemId}/reissue-handover-code`),
    returnItem: (itemId: number, body: PhotoEvidence) => post<CustodyItem>(`${custody}/${itemId}/request-return`, body),
    confirmHandover: (itemId: number, body: PhotoEvidence & { handoverCode: string }) => post<CustodyItem>(`${custody}/${itemId}/confirm-handover`, body),
    confirmReturn: (itemId: number, body: PhotoEvidence & { returnCode: string }) => post<CustodyItem>(`${custody}/${itemId}/confirm-return`, body),
    verify: () => request<ChainResult>(`${order}/custody-chain/verify`),
    charges: () => request<ExtraCharge[]>(charges),
    submitCharge: (body: { reason: string; amount: number; evidencePhotoUrl?: string }) => post<ExtraCharge>(charges, body),
    reviewCharge: (chargeId: number, decision: 'approve' | 'reject', reviewRemark: string) =>
      post<ExtraCharge>(`${charges}/${chargeId}/${decision}`, { reviewRemark }),
    complete: () => post<OrderDetail>(`${order}/complete`),
    cancel: (reason: string) => post<OrderDetail>(`${order}/cancel`, { reason }),
    rate: (score: number, comment: string) => post<OrderDetail>(`${order}/rate`, { score, comment }),
    dispute: (disputeReason: string, evidences: Array<{ photoUrl: string; photoSha256?: string; caption?: string }> = []) => post<OrderDetail>(`${order}/dispute`, { disputeReason, evidences }),
    listOrderMessages: (afterId = 0) => request<OrderMessagePage>(`${order}/messages?afterId=${afterId}`),
    postOrderMessage: (messageType: 'CHECKLIST' | 'MEETUP' | 'TEXT', content: string) => post<OrderMessage>(`${order}/messages`, { messageType, content }),
    listDisputeEvidences: () => request<DisputeEvidence[]>(`${order}/dispute-evidences`),
    addDisputeEvidence: (payload: { photoUrl: string; photoSha256?: string; caption?: string }) => post<DisputeEvidence>(`${order}/dispute-evidences`, payload),
  }
}

export { issueResourceTicket }
export type { ResourceType }
