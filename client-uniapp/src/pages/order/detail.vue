<script setup lang="ts">
import { computed, ref, shallowRef } from 'vue'
import { onHide, onLoad, onShow, onUnload } from '@dcloudio/uni-app'
import { apiOrigin, isWeixin, issueResourceTicket, resolveStreamUrl } from '../../api/http'
import { forOrder } from '../../api/services'
import type { CustodyItem, ExtraCharge, Milestone, OrderDetail, OrderStatus } from '../../api/models'
import Screen from '../../components/Screen.vue'
import ProgressTimeline from '../../components/ProgressTimeline.vue'
import CustodyPanel from '../../components/CustodyPanel.vue'
import ChargePanel from '../../components/ChargePanel.vue'
import OrderActions from '../../components/OrderActions.vue'
import OrderMessagesPanel from '../../components/OrderMessagesPanel.vue'
import { sessionFor } from '../../stores/session'
import { activeOrder, dateTime, money, orderLabel } from '../../utils/catalog'
import { errorText } from '../../utils/envelope'
import { browserEventSource, startProgressSync, type SyncMode } from '../../utils/progressSync'
import { notify } from '../../utils/ui'

const api = shallowRef<ReturnType<typeof forOrder>>()
let orderId = 0
const order = ref<OrderDetail>()
const status = ref<OrderStatus>()
const milestones = ref<Milestone[]>([])
const items = ref<CustodyItem[]>([])
const charges = ref<ExtraCharge[]>([])
const messageRefreshKey = ref(0)
const escort = ref(false)
const error = ref('')
const syncError = ref('')
const supportingError = ref('')
const itemsReady = ref(false)
const chargesReady = ref(false)
const mode = ref<SyncMode>()
const active = computed(() => !!status.value && activeOrder(status.value))
const displayOrder = computed(() => order.value && status.value ? { ...order.value, status: status.value } : order.value)
let stopSync: (() => void) | undefined
let timer: ReturnType<typeof setTimeout> | undefined
let generation = 0
let overviewRequest = 0
let itemsVersion = 0
let chargesVersion = 0

function merge(next: Milestone[]) {
  if (!next.length) return
  const merged = new Map(milestones.value.map(row => [row.id, row]))
  for (const row of next) merged.set(row.id, row)
  milestones.value = [...merged.values()].sort((first, second) => first.id - second.id)
}

function apply(value: OrderDetail) {
  merge(value.milestones)
  if (order.value && value.version < order.value.version) return
  order.value = value
  status.value = value.status
}

async function refreshOrder(epoch = generation) {
  if (!api.value || generation !== epoch) return false
  const ticket = ++overviewRequest
  try {
    const value = await api.value.detail()
    if (generation !== epoch || ticket !== overviewRequest) return false
    apply(value)
    error.value = ''
    return true
  } catch (cause) {
    if (generation === epoch && ticket === overviewRequest) error.value = errorText(cause)
    return false
  }
}

async function refreshSupporting(epoch: number) {
  if (!api.value || generation !== epoch) return
  const client = api.value
  const beforeItems = itemsVersion
  const beforeCharges = chargesVersion
  const results = await Promise.allSettled([client.items(), client.charges()])
  if (generation !== epoch) return
  const [itemResult, chargeResult] = results
  if (itemResult.status === 'fulfilled' && beforeItems === itemsVersion) { items.value = itemResult.value; itemsReady.value = true }
  if (chargeResult.status === 'fulfilled' && beforeCharges === chargesVersion) {
    const approved = chargeResult.value.filter(charge => charge.status === 'APPROVED').reduce((sum, charge) => sum + Math.round(Number(charge.amount) * 100), 0)
    charges.value = chargeResult.value
    chargesReady.value = true
    if (order.value && Math.round(Number(order.value.extraAmount) * 100) !== approved) void refreshOrder(epoch)
  }
  const failure = itemResult.status === 'rejected' ? itemResult : chargeResult.status === 'rejected' ? chargeResult : undefined
  supportingError.value = failure ? `部分托管或增项信息读取失败：${errorText(failure.reason)}` : ''
  timer = setTimeout(() => { void refreshSupporting(epoch) }, 6000)
}

async function exportPdf() {
  if (!orderId) return
  try {
    const result = await issueResourceTicket('EVIDENCE_PDF', String(orderId))
    const url = `${apiOrigin()}/api/v1/orders/${orderId}/evidence-report.pdf?ticket=${encodeURIComponent(result.ticket)}`
    if (!isWeixin()) { window.open(url, '_blank'); return }
    uni.downloadFile({ url, success: file => { if (file.statusCode === 200) uni.openDocument({ filePath: file.tempFilePath, fileType: 'pdf' }) }, fail: () => notify('PDF 存证报告导出失败，请稍后重试') })
  } catch (cause) { notify(errorText(cause)) }
}

function stop() {
  generation++
  clearTimeout(timer)
  stopSync?.()
  stopSync = undefined
}

async function start() {
  const session = sessionFor()
  if (!session || !api.value) return
  escort.value = session.user?.role === 'ESCORT'
  stop()
  mode.value = undefined
  syncError.value = ''
  const epoch = generation
  if (!await refreshOrder(epoch) || epoch !== generation || !api.value || !order.value) return
  const source = browserEventSource()
  stopSync = startProgressSync({
    url: '', resolveStreamUrl: () => resolveStreamUrl(orderId), cursor: milestones.value[milestones.value.length - 1]?.id ?? 0, source,
    poll: api.value.incremental,
    mode: value => { mode.value = value },
    error: value => { syncError.value = value },
    custody: itemChanged,
    charge: chargeChanged,
    message: () => { messageRefreshKey.value++ },
    update: value => {
      merge(value.milestones)
      const changed = value.status && value.status !== status.value
      if (value.status) status.value = value.status
      if (changed || (mode.value === 'sse' && !value.milestones.length)) void refreshOrder(epoch)
    },
  })
  void refreshSupporting(epoch)
}

function checked(value: Milestone) {
  merge([value])
  if (value.milestoneType === 'ARRIVED' && status.value === 'ACCEPTED') status.value = 'ARRIVED'
  if (value.milestoneType === 'ELDER_MET' && status.value === 'ARRIVED') status.value = 'IN_SERVICE'
  notify('打卡已记录')
  void refreshOrder()
}

function itemChanged(item: CustodyItem) {
  if (items.value.some(row => row.id === item.id && row.version > item.version)) return
  itemsVersion++
  items.value = [...items.value.filter(row => row.id !== item.id), item].sort((first, second) => first.id - second.id)
}

function chargeChanged(charge: ExtraCharge) {
  if (charges.value.some(row => row.id === charge.id && row.version > charge.version)) return
  chargesVersion++
  charges.value = [...charges.value.filter(row => row.id !== charge.id), charge].sort((first, second) => second.id - first.id)
  void refreshOrder()
}

onLoad(query => {
  orderId = Number(query?.id)
  if (Number.isSafeInteger(orderId) && orderId > 0) api.value = forOrder(orderId)
  else error.value = '订单编号无效，请从订单列表重新打开'
})
onShow(start)
onHide(stop)
onUnload(stop)
</script>

<template>
  <Screen title="订单跟踪" eyebrow="银发陪诊 · 履约与存证" hint="查看服务进度、物件交还与费用变动。">
    <view v-if="error" class="notice warning">{{ error }} <button v-if="api" class="act quiet" @click="start">重新加载</button></view>
    <view v-else-if="!displayOrder" class="notice">正在读取订单…</view>
    <template v-if="api && displayOrder">
      <view class="panel stack">
        <view class="row spread"><text class="heading">{{ displayOrder.hospitalName }}</text><text class="pill">{{ orderLabel[displayOrder.status] }}</text></view>
        <text class="hint">订单 {{ displayOrder.orderNo }}</text>
        <text>{{ displayOrder.departmentName }} · {{ displayOrder.packageDisplayName }}</text>
        <text>预约：{{ dateTime(displayOrder.appointmentTime) }}（北京时间）</text>
        <text v-if="displayOrder.elderName" class="hint">老人：{{ displayOrder.elderName }} · {{ displayOrder.elderPhoneMasked || '未留电话' }}</text>
        <text v-if="displayOrder.escortDisplayName" class="hint">陪诊员：{{ displayOrder.escortDisplayName }} · {{ displayOrder.escortPhoneMasked || '未留电话' }}</text>
        <text v-if="displayOrder.careTags" class="hint">照护标签：{{ displayOrder.careTags }}</text>
        <text v-if="displayOrder.serviceNote" class="hint">预约备注：{{ displayOrder.serviceNote }}</text>
        <view class="fee-strip"><text>基础 {{ money(displayOrder.baseAmount) }} + 增项 {{ money(displayOrder.extraAmount) }} = 总计</text><text class="price">{{ money(displayOrder.totalAmount) }}</text></view>
      </view>
      <button class="act soft wide" @click="exportPdf">导出 PDF 存证报告</button>
      <OrderMessagesPanel :api="api" :status="displayOrder.status" :refresh-key="messageRefreshKey" />
      <ProgressTimeline :api="api" :escort="escort" :milestones="milestones" :status="displayOrder.status" :mode="mode" :sync-error="syncError" @checked="checked" />
      <view v-if="supportingError" class="notice warning">{{ supportingError }}</view>
      <CustodyPanel v-if="itemsReady" :api="api" :escort="escort" :active="active" :items="items" @changed="itemChanged" />
      <ChargePanel v-if="chargesReady" :api="api" :escort="escort" :active="active" :charges="charges" @changed="chargeChanged" />
      <OrderActions :api="api" :order="displayOrder" :escort="escort" @changed="apply" />
    </template>
  </Screen>
</template>

