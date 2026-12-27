<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { CircleCheckFilled, WarningFilled } from '@element-plus/icons-vue'
import { custodyChain, custodyItems, verifyCustodyChain } from '../api/orders'
import CustodyItems from '../components/CustodyItems.vue'
import PageHeader from '../components/PageHeader.vue'
import { buildChainView } from '../utils/chain'
import { dateTime, parseOrderId } from '../utils/format'
import { custodyActions, enumLabel } from '../utils/labels'
import { useRequest } from '../utils/use-request'

const route = useRoute()
const router = useRouter()
const input = ref('')
const inputError = ref('')
const activeOrder = ref<number | null>(null)
const { data: items, error: itemsError, load: loadItems, reset: resetItems } = useRequest((signal, id: number) => custodyItems(id, signal))
const { data: blocks, error: blocksError, load: loadBlocks, reset: resetBlocks } = useRequest((signal, id: number) => custodyChain(id, signal))
const { data: verdict, loading, error, load: verify, reset: resetVerdict } = useRequest((signal, id: number) => verifyCustodyChain(id, signal))
const chain = computed(() => buildChainView(verdict.value, blocks.value ?? []))

function load(id: number) {
  activeOrder.value = id
  resetItems()
  resetBlocks()
  resetVerdict()
  void Promise.all([loadItems(id), loadBlocks(id), verify(id)])
}

watch(() => route.query.orderId, (value) => {
  input.value = typeof value === 'string' ? value : ''
  const id = parseOrderId(value)
  inputError.value = value != null && !id ? '请输入有效的数字订单 ID' : ''
  if (id) load(id)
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
  if (route.query.orderId === String(id)) load(id)
  else await router.replace({ name: 'custody', query: { orderId: id } })
}
</script>

<template>
  <PageHeader eyebrow="平台运营 / 存证" title="物件存证验链" description="核对物件交接与归还凭证，并查看服务端 SHA-256 存证链校验结果。" />
  <section class="panel padded-panel">
    <form class="toolbar inner-toolbar" @submit.prevent="submit">
      <label class="filter-field"><span>订单 ID</span><el-input v-model="input" inputmode="numeric" placeholder="输入数字订单 ID" clearable /></label>
      <el-button type="primary" native-type="submit" :loading="loading">一键验链</el-button>
    </form>
    <el-alert v-if="inputError" :title="inputError" type="error" show-icon :closable="false" />
    <div v-if="activeOrder" class="section-gap">
      <div v-if="chain.state === 'verified' || chain.state === 'tampered'" class="verification-seal" :class="chain.state" role="status">
        <el-icon :size="28"><CircleCheckFilled v-if="chain.state === 'verified'" /><WarningFilled v-else /></el-icon>
        <div v-if="chain.state === 'verified'"><strong>验链通过</strong><div>订单 #{{ activeOrder }} · {{ chain.totalBlocks }} 个区块已通过服务端校验</div></div>
        <div v-else><strong>发现存证链完整性异常</strong><div>异常区块：{{ chain.brokenSeqNo === null ? '未定位' : `#${chain.brokenSeqNo}` }} · {{ chain.reason || '服务端未返回具体原因' }}</div></div>
      </div>
      <el-alert v-else-if="chain.state === 'empty'" type="info" title="暂无存证区块" show-icon :closable="false" />
      <el-alert v-else-if="loading" type="info" title="正在校验存证链…" show-icon :closable="false" />
      <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
    </div>
  </section>
  <template v-if="activeOrder">
    <section class="panel padded-panel section-gap">
      <div class="panel-heading"><h2>托管物件 · 订单 #{{ activeOrder }}</h2></div>
      <el-alert v-if="itemsError" :title="itemsError" type="error" show-icon :closable="false" />
      <CustodyItems v-else-if="items" :items="items" />
      <p v-else class="muted">正在加载物件凭证…</p>
    </section>
    <section class="panel padded-panel section-gap">
      <div class="panel-heading"><div><h2>哈希链区块</h2><p class="muted">按序号展示上一块哈希、当前块哈希及照片摘要。</p></div><el-tag effect="plain">SHA-256</el-tag></div>
      <el-alert v-if="blocksError && !verdict" class="request-error" :title="blocksError" type="error" show-icon :closable="false" />
      <el-empty v-if="chain.blocks.length === 0" :description="loading ? '正在加载区块' : '暂无区块'" :image-size="66" />
      <ol v-else class="chain-list">
        <li v-for="block in chain.blocks" :key="block.id" class="chain-block" :class="{ tampered: block.tampered }">
          <header><div class="actions"><span class="block-seq">#{{ block.seqNo }}</span><strong>{{ enumLabel(custodyActions, block.action) }}</strong><el-tag v-if="block.tampered" type="danger">异常区块</el-tag></div><time>{{ dateTime(block.createdAt) }}</time></header>
          <p class="muted">物件 #{{ block.itemId }} · 操作者 #{{ block.actorUserId }}</p>
          <dl class="hash-grid">
            <div><dt>上一块哈希</dt><dd><code>{{ block.prevHash || '—' }}</code></dd></div>
            <div><dt>当前块哈希</dt><dd><code>{{ block.currentHash || '—' }}</code></dd></div>
            <div><dt>照片 SHA-256</dt><dd><code>{{ block.photoSha256 ?? '—' }}</code></dd></div>
          </dl>
        </li>
      </ol>
    </section>
  </template>
</template>
