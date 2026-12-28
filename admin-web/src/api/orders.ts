import type { OrderStatus, PageQuery, PageResponse } from '../types/common'
import type { CustodyChainBlock, CustodyChainVerification, CustodyItem } from '../types/custody'
import type { ArbitrateOrderRequest, ExtraCharge, OrderDetail, OrderMessage, OrderMessagePage, OrderDisputeEvidence, OrderSummary } from '../types/orders'
import { get, post } from './client'

export const listOrders = (query: PageQuery & { status?: OrderStatus }, signal?: AbortSignal) =>
  get<PageResponse<OrderSummary>>('/orders', query, signal)

export const orderDetail = (orderId: number, signal?: AbortSignal) =>
  get<OrderDetail>(`/orders/${orderId}`, undefined, signal)

export const custodyItems = (orderId: number, signal?: AbortSignal) =>
  get<CustodyItem[]>(`/orders/${orderId}/custody-items`, undefined, signal)

export const extraCharges = (orderId: number, signal?: AbortSignal) =>
  get<ExtraCharge[]>(`/orders/${orderId}/extra-charges`, undefined, signal)

export const custodyChain = (orderId: number, signal?: AbortSignal) =>
  get<CustodyChainBlock[]>(`/orders/${orderId}/custody-chain`, undefined, signal)

export const verifyCustodyChain = (orderId: number, signal?: AbortSignal) =>
  get<CustodyChainVerification>(`/orders/${orderId}/custody-chain/verify`, undefined, signal)

export const listOrderMessages = (orderId: number, afterId = 0, signal?: AbortSignal) =>
  get<OrderMessagePage>(`/orders/${orderId}/messages`, { afterId }, signal)

export const listDisputeEvidences = (orderId: number, signal?: AbortSignal) =>
  get<OrderDisputeEvidence[]>(`/orders/${orderId}/dispute-evidences`, undefined, signal)

export const arbitrateOrder = (orderId: number, data: ArbitrateOrderRequest) =>
  post<OrderDetail>(`/admin/orders/${orderId}/arbitrate`, data)
