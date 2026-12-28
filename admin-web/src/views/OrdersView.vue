<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { custodyItems, extraCharges, listDisputeEvidences, listOrderMessages, listOrders, orderDetail } from '../api/orders'
import { ElMessage } from 'element-plus'
import ArbitrationDialog from '../components/ArbitrationDialog.vue'
import CustodyItems from '../components/CustodyItems.vue'
import EvidencePhoto from '../components/EvidencePhoto.vue'
import OrderOverview from '../components/OrderOverview.vue'
import PageHeader from '../components/PageHeader.vue'
import type { OrderStatus } from '../types/common'
import { dateTime, money, parseOrderId } from '../utils/format'
import { chargeStatuses, enumLabel, orderStatuses, statusTone } from '../utils/labels'
import { useOrderStream } from '../utils/use-order-stream'
import { usePage } from '../utils/use-page'
import { useRequest } from '../utils/use-request'
import { downloadEvidencePdf } from '../utils/evidence-pdf'
import { errorText } from '../api/response'

const route = useRoute()
const router = useRouter()
const status = ref<OrderStatus | ''>('')
const { rows, total, page, size, loading, error, reload, applyFilters } = usePage(listOrders, () => ({ status: status.value || undefined }))
const currentId = ref<number | null>(null)
const drawer = ref(false)
const arbitration = ref(false)
const tab = ref('overview')
const detail = useRequest((signal, id: number) => orderDetail(id, signal))
const items = useRequest((signal, id: number) => custodyItems(id, signal))
const charges = useRequest((signal, id: number) => extraCharges(id, signal))
const messages = useRequest((signal, id: number) => listOrderMessages(id, 0, signal))
const disputeEvidences = useRequest((signal, id: number) => listDisputeEvidences(id, signal))
const pdfLoading = ref(false)
const { data: order, loading: detailLoading, error: detailError } = detail
const { data: custody, loading: custodyLoading, error: custodyError } = items
const { data: fees, loading: feeLoading, error: feeError } = charges

function refresh() {
  if (!drawer.value || !currentId.value) return
  const id = currentId.value
  void Promise.all([detail.load(id), items.load(id), charges.load(id), messages.load(id), disputeEvidences.load(id)])
}

const stream = useOrderStream(refresh)
const { state, lastEvent, streamError } = stream
const streamLabels = { off: '未开启', connecting: '连接中', live: '实时连接', retrying: '重连中', unavailable: '连接不可用' }
const eventLabels = {
  ORDER_SNAPSHOT: '订单快照', ORDER_GRABBED: '订单接单', MILESTONE_RECORDED: '履约打卡',
  ORDER_STATUS_CHANGED: '状态变更', ORDER_RATED: '订单评价', CUSTODY_EVENT: '物件托管', EXTRA_CHARGE_EVENT: '增项费用', ORDER_MESSAGE: '履约沟通',
}

function resetDetail() {
  stream.stop()
  detail.reset()
  items.reset()
  charges.reset()
  messages.reset()
  disputeEvidences.reset()
  arbitration.value = false
}

async function exportPdf() {
  if (!currentId.value || pdfLoading.value) return
  pdfLoading.value = true
  try { await downloadEvidencePdf(currentId.value); ElMessage.success('PDF 存证报告已导出') }
  catch (cause) { ElMessage.error(errorText(cause)) }
  finally { pdfLoading.value = false }
}

function toggleStream() {
  if (state.value !== 'off' && state.value !== 'unavailable') stream.stop()
  else if (currentId.value) stream.start(currentId.value)
}

function closeDrawer() {
  resetDetail()
  currentId.value = null
  if (route.query.orderId) void router.replace({ name: 'orders' })
}

watch(() => route.query.orderId, (value) => {
  resetDetail()
  currentId.value = parseOrderId(value)
  drawer.value = currentId.value !== null
  tab.value = 'overview'
  refresh()
}, { immediate: true })

function arbitrationSaved(id: number) {
  void reload()
  if (currentId.value === id) refresh()
}
</script>

<template>
  <PageHeader eyebrow="平台运营 / 履约" title="全局订单与仲裁" description="查询全平台订单、跟进履约凭证，并处理订单纠纷。" />
  <section class="panel data-panel">
    <div class="toolbar">
      <label class="filter-field"><span>订单状态</span><el-select v-model="status" clearable placeholder="全部状态" aria-label="订单状态" @change="applyFilters">
        <el-option v-for="(label, value) in orderStatuses" :key="value" :label="label" :value="value" />
      </el-select></label>
      <el-button :loading="loading" @click="reload">刷新</el-button>
    </div>
    <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
    <el-table v-loading="loading" :data="rows" row-key="orderId" empty-text="暂无订单">
      <el-table-column label="订单编号" min-width="200"><template #default="{ row }"><strong>{{ row.orderNo }}</strong><small class="cell-secondary">#{{ row.orderId }} · {{ row.packageDisplayName }}</small></template></el-table-column>
      <el-table-column label="医院" min-width="160"><template #default="{ row }">{{ row.hospitalName }}<small class="cell-secondary">{{ [row.hospitalCampus, row.departmentName].filter(Boolean).join(' · ') }}</small></template></el-table-column>
      <el-table-column label="预约时间" min-width="165"><template #default="{ row }">{{ dateTime(row.appointmentTime) }}</template></el-table-column>
      <el-table-column label="陪诊员" min-width="100"><template #default="{ row }">{{ row.escortDisplayName || '未分配' }}</template></el-table-column>
      <el-table-column label="合计" min-width="100"><template #default="{ row }">{{ money(row.totalAmount) }}</template></el-table-column>
      <el-table-column label="状态" width="100"><template #default="{ row }"><el-tag :type="statusTone(row.status)">{{ enumLabel(orderStatuses, row.status) }}</el-tag></template></el-table-column>
      <el-table-column label="操作" width="90"><template #default="{ row }"><RouterLink class="text-link" :to="{ name: 'orders', query: { orderId: row.orderId } }">详情</RouterLink></template></el-table-column>
    </el-table>
    <div class="pagination"><el-pagination v-model:current-page="page" :page-size="size" :total="total" layout="total, prev, pager, next" /></div>
  </section>
  <el-drawer v-model="drawer" :title="`订单详情 · #${currentId ?? '—'}`" size="min(820px, 100vw)" destroy-on-close @close="closeDrawer">
    <div class="drawer-toolbar">
      <div class="actions"><el-tag :type="state === 'live' ? 'success' : 'info'" effect="plain">{{ streamLabels[state] }}</el-tag><el-button size="small" @click="toggleStream">{{ state === 'unavailable' ? '重新连接实时监控' : state === 'off' ? '开启实时监控' : '停止实时监控' }}</el-button></div>
      <div class="actions"><el-button size="small" @click="refresh">刷新详情</el-button><el-button size="small" :loading="pdfLoading" @click="exportPdf">导出 PDF 存证报告</el-button><RouterLink v-if="currentId" class="text-link" :to="{ name: 'custody', query: { orderId: currentId } }">验链</RouterLink><el-button v-if="order?.status === 'DISPUTED'" size="small" type="danger" @click="arbitration = true">处理仲裁</el-button></div>
    </div>
    <el-alert v-if="streamError" class="request-error" :title="streamError" type="warning" show-icon :closable="false" />
    <p v-if="lastEvent" class="muted stream-event">最新事件：{{ eventLabels[lastEvent.eventType] || lastEvent.eventType }} · {{ dateTime(lastEvent.publishedAt) }}</p>
    <el-tabs v-model="tab">
      <el-tab-pane label="订单与履约" name="overview">
        <div v-loading="detailLoading && !order" class="drawer-content">
          <el-alert v-if="detailError" class="request-error" :title="detailError" type="error" show-icon :closable="false" />
          <OrderOverview v-if="order" :order="order" />
        </div>
      </el-tab-pane>
      <el-tab-pane label="履约沟通记录" name="messages">
        <div v-loading="messages.loading.value" class="drawer-content"><el-alert v-if="messages.error.value" :title="messages.error.value" type="error" show-icon :closable="false" /><el-empty v-if="!messages.loading.value && messages.data.value?.messages.length === 0" description="暂无沟通记录" :image-size="48" /><article v-for="message in messages.data.value?.messages || []" :key="message.id" class="message-record"><div class="actions"><el-tag effect="plain">{{ message.messageType }}</el-tag><el-tag type="info">{{ message.senderRole }}</el-tag><time>{{ dateTime(message.createdAt) }}</time></div><p>{{ message.content }}</p></article></div>
      </el-tab-pane>
      <el-tab-pane label="纠纷举证材料" name="evidences">
        <div v-loading="disputeEvidences.loading.value" class="drawer-content"><el-alert v-if="disputeEvidences.error.value" :title="disputeEvidences.error.value" type="error" show-icon :closable="false" /><el-empty v-if="!disputeEvidences.loading.value && disputeEvidences.data.value?.length === 0" description="暂无举证材料" :image-size="48" /><article v-for="evidence in disputeEvidences.data.value || []" :key="evidence.id" class="evidence-record"><EvidencePhoto :path="evidence.photoUrl" label="纠纷举证照片" /><el-tag effect="plain">{{ evidence.photoSha256 }}</el-tag><p>{{ evidence.caption }}</p><small>{{ evidence.uploaderRole }} · {{ dateTime(evidence.createdAt) }}</small></article></div>
      </el-tab-pane>
      <el-tab-pane label="托管物件" name="custody">
        <div v-loading="custodyLoading && !custody" class="drawer-content">
          <el-alert v-if="custodyError" :title="custodyError" type="error" show-icon :closable="false" />
          <CustodyItems v-if="custody" :items="custody" />
        </div>
      </el-tab-pane>
      <el-tab-pane label="增项费用" name="charges">
        <div v-loading="feeLoading && !fees" class="drawer-content">
          <el-alert v-if="feeError" :title="feeError" type="error" show-icon :closable="false" />
          <el-table v-if="fees" :data="fees" row-key="id" empty-text="暂无增项费用">
            <el-table-column label="增项原因" min-width="180"><template #default="{ row }">{{ row.reason }}<small class="cell-secondary">{{ dateTime(row.createdAt) }}</small></template></el-table-column>
            <el-table-column label="费用" width="100"><template #default="{ row }">{{ money(row.amount) }}</template></el-table-column>
            <el-table-column label="审核状态" min-width="130"><template #default="{ row }"><el-tag :type="statusTone(row.status)">{{ enumLabel(chargeStatuses, row.status) }}</el-tag><small v-if="row.reviewRemark" class="cell-secondary">{{ row.reviewRemark }}</small></template></el-table-column>
            <el-table-column label="照片" min-width="100"><template #default="{ row }"><EvidencePhoto :path="row.evidencePhotoUrl" label="增项凭证照片" /></template></el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>
  </el-drawer>
  <ArbitrationDialog v-model="arbitration" :order="order" @saved="arbitrationSaved" />
</template>
