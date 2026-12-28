<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { CircleCheckFilled, CopyDocument, WarningFilled } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { custodyChain, custodyItems, verifyCustodyChain } from '../api/orders'
import CustodyItems from '../components/CustodyItems.vue'
import PageHeader from '../components/PageHeader.vue'
import { buildChainView } from '../utils/chain'
import { dateTime, parseOrderId } from '../utils/format'
import { custodyActions, enumLabel } from '../utils/labels'
import { useRequest } from '../utils/use-request'
import { downloadEvidencePdf } from '../utils/evidence-pdf'
import { errorText } from '../api/response'

const route = useRoute()
const router = useRouter()
const input = ref('')
const inputError = ref('')
const activeOrder = ref<number | null>(null)
const viewMode = ref<'timeline' | 'ledger'>('timeline')
const scanIndex = ref(0)
const expanded = ref<number | null>(null)
const scanning = ref(false)
const pdfLoading = ref(false)
const { data: items, error: itemsError, load: loadItems, reset: resetItems } = useRequest((signal, id: number) => custodyItems(id, signal))
const { data: blocks, error: blocksError, load: loadBlocks, reset: resetBlocks } = useRequest((signal, id: number) => custodyChain(id, signal))
const { data: verdict, loading, error, load: verify, reset: resetVerdict } = useRequest((signal, id: number) => verifyCustodyChain(id, signal))
const chain = computed(() => buildChainView(verdict.value, blocks.value ?? []))
const visibleBlocks = computed(() => chain.value.blocks.slice(0, scanning.value ? scanIndex.value : chain.value.blocks.length))

function shortHash(value: string | null) {
  if (!value) return '—'
  return `${value.slice(0, 10)}…${value.slice(-8)}`
}

async function copy(value: string | null) {
  if (!value) return
  await navigator.clipboard.writeText(value)
  ElMessage.success('哈希已复制')
}

async function animateScan(total: number) {
  scanning.value = true
  scanIndex.value = 0
  const step = total ? 450 / total : 450
  for (let index = 0; index < total; index += 1) {
    await new Promise((resolve) => window.setTimeout(resolve, step))
    scanIndex.value = index + 1
  }
  scanning.value = false
}

async function load(id: number) {
  activeOrder.value = id
  resetItems()
  resetBlocks()
  resetVerdict()
  scanIndex.value = 0
  const results = await Promise.all([loadItems(id), loadBlocks(id), verify(id)])
  void results
  await animateScan((blocks.value ?? []).length)
}

watch(() => route.query.orderId, (value) => {
  input.value = typeof value === 'string' ? value : ''
  const id = parseOrderId(value)
  inputError.value = value != null && !id ? '请输入有效的数字订单 ID' : ''
  if (id) void load(id)
  else {
    activeOrder.value = null
    resetItems()
    resetBlocks()
    resetVerdict()
  }
}, { immediate: true })

async function submit() {
  const id = parseOrderId(input.value)
  inputError.value = id ? '' : '请输入有效的数字订单 ID'
  if (!id) return
  if (route.query.orderId === String(id)) void load(id)
  else await router.replace({ name: 'custody', query: { orderId: id } })
}

async function exportPdf() {
  if (!activeOrder.value || pdfLoading.value) return
  pdfLoading.value = true
  try { await downloadEvidencePdf(activeOrder.value); ElMessage.success('PDF 存证报告已导出') }
  catch (cause) { ElMessage.error(errorText(cause)) }
  finally { pdfLoading.value = false }
}
</script>

<template>
  <PageHeader eyebrow="平台运营 / 存证" title="物件存证验链" description="核对物件交接与归还凭证，查看服务端 SHA-256 存证链校验结果。">
    <template #actions><el-button v-if="activeOrder" :loading="pdfLoading" @click="exportPdf">导出 PDF 存证报告</el-button><el-button v-if="activeOrder" :icon="CopyDocument" @click="copy(JSON.stringify(chain.blocks))">复制验链摘要</el-button></template>
  </PageHeader>
  <section class="panel padded-panel">
    <form class="toolbar inner-toolbar" @submit.prevent="submit"><label class="filter-field"><span>订单 ID</span><el-input v-model="input" inputmode="numeric" placeholder="输入数字订单 ID" clearable /></label><el-button type="primary" native-type="submit" :loading="loading">一键验链</el-button></form>
    <el-alert v-if="inputError" :title="inputError" type="error" show-icon :closable="false" />
    <div v-if="activeOrder" class="section-gap">
      <div v-if="chain.state === 'verified' || chain.state === 'tampered'" class="verification-seal" :class="chain.state" role="status"><el-icon :size="28"><CircleCheckFilled v-if="chain.state === 'verified'" /><WarningFilled v-else /></el-icon><div v-if="chain.state === 'verified'"><strong>验链通过</strong><div>订单 #{{ activeOrder }} · {{ chain.totalBlocks }} 个区块均通过服务端校验</div></div><div v-else><strong>发现存证链完整性异常</strong><div>异常区块：{{ chain.brokenSeqNo === null ? '未定位' : `#${chain.brokenSeqNo}` }} · {{ chain.reason || '服务端未返回具体原因' }}</div></div></div>
      <el-alert v-else-if="chain.state === 'empty'" type="info" title="暂无存证区块" show-icon :closable="false" />
      <el-alert v-else-if="loading || scanning" type="info" title="正在逐块校验存证链…" show-icon :closable="false" />
      <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
    </div>
  </section>
  <template v-if="activeOrder">
    <section class="panel padded-panel section-gap"><div class="panel-heading"><h2>托管物件 · 订单 #{{ activeOrder }}</h2><el-tag effect="plain">凭证清单</el-tag></div><el-alert v-if="itemsError" :title="itemsError" type="error" show-icon :closable="false" /><CustodyItems v-else-if="items" :items="items" /><p v-else class="muted">正在加载物件凭证…</p></section>
    <section class="panel padded-panel section-gap">
      <div class="panel-heading"><div><h2>互锁哈希链</h2><p class="muted">绿色连接表示前后哈希一致，红色断裂标记表示校验异常。</p></div><el-radio-group v-model="viewMode" size="small"><el-radio-button label="timeline">时间轴</el-radio-button><el-radio-button label="ledger">区块账本</el-radio-button></el-radio-group></div>
      <el-alert v-if="blocksError && !verdict" class="request-error" :title="blocksError" type="error" show-icon :closable="false" />
      <el-empty v-if="chain.blocks.length === 0" :description="loading ? '正在加载区块' : '暂无区块'" :image-size="66" />
      <ol v-else-if="viewMode === 'timeline'" class="chain-list"><li v-for="block in visibleBlocks" :key="block.id" class="chain-block" :class="{ tampered: block.tampered }"><header><div class="actions"><span class="block-seq">#{{ block.seqNo }}</span><strong>{{ enumLabel(custodyActions, block.action) }}</strong><el-tag v-if="block.tampered" type="danger">断链异常</el-tag></div><time>{{ dateTime(block.createdAt) }}</time></header><p class="muted">物件 #{{ block.itemId }} · 操作人 #{{ block.actorUserId }}</p><dl class="hash-grid"><div><dt>上一块哈希</dt><dd><button class="hash-pill" @click="copy(block.prevHash)">{{ shortHash(block.prevHash) }} <el-icon><CopyDocument /></el-icon></button></dd></div><div><dt>当前块哈希</dt><dd><button class="hash-pill" @click="copy(block.currentHash)">{{ shortHash(block.currentHash) }} <el-icon><CopyDocument /></el-icon></button></dd></div><div><dt>照片 SHA-256</dt><dd><button class="hash-pill" @click="copy(block.photoSha256)">{{ shortHash(block.photoSha256) }} <el-icon><CopyDocument /></el-icon></button></dd></div></dl><el-button text size="small" @click="expanded = expanded === block.id ? null : block.id">{{ expanded === block.id ? '收起详情' : '展开完整哈希与载荷' }}</el-button><div v-if="expanded === block.id" class="hash-detail"><p><strong>prevHash</strong><br><code>{{ block.prevHash }}</code></p><p><strong>currentHash</strong><br><code>{{ block.currentHash }}</code></p><p><strong>payloadSummary</strong><br>{{ block.payloadSummary || '—' }}</p></div></li></ol>
      <div v-else class="ledger-table"><el-table :data="visibleBlocks" row-key="id"><el-table-column prop="seqNo" label="#" width="70" /><el-table-column label="动作" min-width="140"><template #default="{ row }">{{ enumLabel(custodyActions, row.action) }}</template></el-table-column><el-table-column label="当前哈希" min-width="210"><template #default="{ row }"><button class="hash-pill" @click="copy(row.currentHash)">{{ shortHash(row.currentHash) }}</button></template></el-table-column><el-table-column label="时间" min-width="170"><template #default="{ row }">{{ dateTime(row.createdAt) }}</template></el-table-column><el-table-column label="校验" width="110"><template #default="{ row }"><span class="status-line"><span class="status-dot" :class="row.tampered ? 'status-danger' : 'status-success'" />{{ row.tampered ? '断链' : '通过' }}</span></template></el-table-column></el-table></div>
    </section>
  </template>
</template>
