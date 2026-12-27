<script setup lang="ts">
import { reactive, ref } from 'vue'
import { listAuditLogs } from '../api/admin'
import PageHeader from '../components/PageHeader.vue'
import type { AuditLog } from '../types/admin'
import { dateTime } from '../utils/format'
import { enumLabel, roleLabels } from '../utils/labels'
import { usePage } from '../utils/use-page'

const draft = reactive({ action: '', resourceType: '' })
const filters = ref<{ action?: string; resourceType?: string }>({})
const { rows, total, page, size, loading, error, applyFilters } = usePage(listAuditLogs, () => filters.value)
const selected = ref<AuditLog | null>(null)
const dialog = ref(false)

function search() {
  filters.value = { action: draft.action.trim() || undefined, resourceType: draft.resourceType.trim() || undefined }
  applyFilters()
}

function clear() {
  draft.action = ''
  draft.resourceType = ''
  search()
}

function open(log: AuditLog) {
  selected.value = log
  dialog.value = true
}
</script>

<template>
  <PageHeader eyebrow="平台运营 / 审计" title="操作审计日志" description="查询平台操作记录，并通过追踪号关联请求。" />
  <section class="panel data-panel">
    <form class="toolbar" @submit.prevent="search">
      <label class="filter-field"><span>操作类型</span><el-input v-model="draft.action" placeholder="如 ORDER_ARBITRATED" clearable /></label>
      <label class="filter-field"><span>资源类型</span><el-input v-model="draft.resourceType" placeholder="如 ORDER" clearable /></label>
      <el-button type="primary" native-type="submit" :loading="loading">查询</el-button>
      <el-button @click="clear">清空</el-button>
    </form>
    <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
    <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无匹配的审计记录">
      <el-table-column label="操作时间" min-width="165"><template #default="{ row }">{{ dateTime(row.createdAt) }}</template></el-table-column>
      <el-table-column label="操作" min-width="215"><template #default="{ row }"><code>{{ row.action }}</code></template></el-table-column>
      <el-table-column label="资源" min-width="150"><template #default="{ row }">{{ row.resourceType }}<small class="cell-secondary">{{ row.resourceId ?? '—' }}</small></template></el-table-column>
      <el-table-column label="操作者" min-width="105"><template #default="{ row }">{{ enumLabel(roleLabels, row.actorRole) }}<small v-if="row.actorUserId" class="cell-secondary">#{{ row.actorUserId }}</small></template></el-table-column>
      <el-table-column label="追踪号" prop="traceId" min-width="175" show-overflow-tooltip />
      <el-table-column label="记录" width="85"><template #default="{ row }"><el-button type="primary" link @click="open(row)">详情</el-button></template></el-table-column>
    </el-table>
    <div class="pagination"><el-pagination v-model:current-page="page" :page-size="size" :total="total" layout="total, prev, pager, next" /></div>
  </section>
  <el-dialog v-model="dialog" title="审计记录详情" width="min(650px, 92vw)">
    <div v-if="selected" class="stack">
      <strong>{{ selected.action }} · {{ selected.resourceType }} {{ selected.resourceId }}</strong>
      <span>追踪号：<code>{{ selected.traceId ?? '—' }}</code></span>
      <span>来源 IP：{{ selected.clientIp ?? '—' }}</span>
      <pre class="audit-detail">{{ selected.detail || '无操作详情' }}</pre>
    </div>
  </el-dialog>
</template>
