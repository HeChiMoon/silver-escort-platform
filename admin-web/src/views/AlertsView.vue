<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { handleAlert, listAlerts } from '../api/admin'
import { errorText } from '../api/response'
import PageHeader from '../components/PageHeader.vue'
import { usePatrolStore } from '../stores/patrol'
import type { HandleAlertRequest, OrderAlert } from '../types/admin'
import type { AlertStatus, AlertType } from '../types/common'
import { dateTime } from '../utils/format'
import { alertStatuses, alertTypes, enumLabel, severityLabels, statusTone } from '../utils/labels'
import { usePage } from '../utils/use-page'

const status = ref<AlertStatus | ''>('')
const alertType = ref<AlertType | ''>('')
const { rows, page, size, total, error, loading, reload, applyFilters } = usePage(listAlerts, () => ({
  status: status.value || undefined, alertType: alertType.value || undefined,
}))
const patrol = usePatrolStore()
watch(() => patrol.revision, reload)

const selected = ref<OrderAlert | null>(null)
const dialog = ref(false)
const saving = ref(false)
const saveError = ref('')
const form = reactive<HandleAlertRequest>({ status: 'HANDLED', handledNote: '' })

function open(alert: OrderAlert) {
  selected.value = alert
  form.status = 'HANDLED'
  form.handledNote = ''
  saveError.value = ''
  dialog.value = true
}

async function submit() {
  if (!selected.value || saving.value) return
  saving.value = true
  saveError.value = ''
  try {
    await handleAlert(selected.value.id, { status: form.status, handledNote: form.handledNote?.trim() })
    dialog.value = false
    ElMessage.success('告警处理结果已保存')
    await reload()
  } catch (cause) {
    saveError.value = errorText(cause)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <PageHeader eyebrow="平台运营 / 巡检" title="超时告警中心" description="处理到院超时、履约停滞和物件未归还告警。">
    <template #actions><el-button type="primary" :icon="Refresh" :loading="patrol.running" @click="patrol.run">立即巡检</el-button></template>
  </PageHeader>
  <el-alert v-if="patrol.latest" class="request-error" type="success" show-icon :closable="false"
    :title="`最近巡检：${dateTime(patrol.latest.executedAt)} · 新增 ${patrol.latest.totalCreated} 条告警`" />
  <section class="panel data-panel">
    <div class="toolbar">
      <label class="filter-field"><span>处理状态</span><el-select v-model="status" clearable placeholder="全部状态" aria-label="处理状态" @change="applyFilters">
        <el-option v-for="(label, value) in alertStatuses" :key="value" :label="label" :value="value" />
      </el-select></label>
      <label class="filter-field"><span>告警类型</span><el-select v-model="alertType" clearable placeholder="全部类型" aria-label="告警类型" @change="applyFilters">
        <el-option v-for="(label, value) in alertTypes" :key="value" :label="label" :value="value" />
      </el-select></label>
      <el-button :loading="loading" @click="reload">刷新</el-button>
    </div>
    <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
    <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无告警">
      <el-table-column label="告警" min-width="250">
        <template #default="{ row }"><strong>{{ enumLabel(alertTypes, row.alertType) }}</strong><small class="cell-secondary">{{ row.message }}</small></template>
      </el-table-column>
      <el-table-column label="订单" width="100">
        <template #default="{ row }"><RouterLink class="text-link" :to="{ name: 'orders', query: { orderId: row.orderId } }">#{{ row.orderId }}</RouterLink></template>
      </el-table-column>
      <el-table-column label="级别" width="85">
        <template #default="{ row }"><el-tag :type="statusTone(row.severity)">{{ enumLabel(severityLabels, row.severity) }}</el-tag></template>
      </el-table-column>
      <el-table-column label="状态" min-width="135">
        <template #default="{ row }"><el-tag :type="statusTone(row.status)">{{ enumLabel(alertStatuses, row.status) }}</el-tag><small v-if="row.handledNote" class="cell-secondary">{{ row.handledNote }}</small></template>
      </el-table-column>
      <el-table-column label="触发时间" min-width="165"><template #default="{ row }">{{ dateTime(row.createdAt) }}</template></el-table-column>
      <el-table-column label="操作" width="85"><template #default="{ row }"><el-button v-if="row.status === 'OPEN'" type="primary" link @click="open(row)">处理</el-button><span v-else>—</span></template></el-table-column>
    </el-table>
    <div class="pagination"><el-pagination v-model:current-page="page" :page-size="size" :total="total" layout="total, prev, pager, next" /></div>
  </section>
  <el-dialog v-model="dialog" title="处理告警" width="min(520px, 92vw)" :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving">
    <div v-if="selected" class="record-summary"><strong>{{ enumLabel(alertTypes, selected.alertType) }} · 订单 #{{ selected.orderId }}</strong><span>{{ selected.message }}</span></div>
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="处理结果" for="alert-status" required>
        <el-select id="alert-status" v-model="form.status"><el-option label="标记已处理" value="HANDLED" /><el-option label="忽略告警" value="DISMISSED" /></el-select>
      </el-form-item>
      <el-form-item label="处理备注" for="handled-note"><el-input id="handled-note" v-model="form.handledNote" type="textarea" :rows="3" maxlength="500" show-word-limit /></el-form-item>
      <el-alert v-if="saveError" :title="saveError" type="error" :closable="false" show-icon />
      <div class="dialog-actions"><el-button :disabled="saving" @click="dialog = false">取消</el-button><el-button type="primary" native-type="submit" :loading="saving">保存结果</el-button></div>
    </el-form>
  </el-dialog>
</template>
