<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { auditEscort, listEscorts } from '../api/admin'
import { errorText } from '../api/response'
import EvidencePhoto from '../components/EvidencePhoto.vue'
import PageHeader from '../components/PageHeader.vue'
import type { EscortAuditRequest, EscortProfile } from '../types/admin'
import type { EscortAuditStatus } from '../types/common'
import { dateTime } from '../utils/format'
import { enumLabel, escortStatuses, statusTone } from '../utils/labels'
import { usePage } from '../utils/use-page'

const status = ref<EscortAuditStatus | ''>('')
const { rows, total, page, size, loading, error, reload, applyFilters } = usePage(listEscorts, () => ({ auditStatus: status.value || undefined }))
const selected = ref<EscortProfile | null>(null)
const showDialog = ref(false)
const saving = ref(false)
const saveError = ref('')
const blacklistConfirmed = ref(false)
const form = reactive<EscortAuditRequest>({ auditStatus: 'APPROVED', auditRemark: '' })

function openAudit(profile: EscortProfile) {
  selected.value = profile
  form.auditStatus = profile.auditStatus === 'PENDING' ? 'APPROVED' : profile.auditStatus
  form.auditRemark = profile.auditRemark ?? ''
  saveError.value = ''
  blacklistConfirmed.value = false
  showDialog.value = true
}

async function submit() {
  if (!selected.value || saving.value || (form.auditStatus === 'BLACKLISTED' && !blacklistConfirmed.value)) return
  saving.value = true
  saveError.value = ''
  try {
    await auditEscort(selected.value.id, { auditStatus: form.auditStatus, auditRemark: form.auditRemark?.trim() })
    showDialog.value = false
    ElMessage.success('资质审核结果已保存')
    await reload()
  } catch (cause) {
    saveError.value = errorText(cause)
  } finally {
    saving.value = false
  }
}

</script>

<template>
  <PageHeader eyebrow="平台运营 / 资质" title="陪诊员审核" description="核对陪诊员资质与证件照片，记录审核结论或执行拉黑。" />
  <section class="panel data-panel">
    <div class="toolbar">
      <label class="filter-field"><span>审核状态</span><el-select v-model="status" clearable placeholder="全部状态" aria-label="审核状态" @change="applyFilters">
        <el-option v-for="(label, value) in escortStatuses" :key="value" :label="label" :value="value" />
      </el-select></label>
      <el-button :loading="loading" @click="reload">刷新</el-button>
    </div>
    <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
    <el-table v-loading="loading" :data="rows" row-key="id" empty-text="暂无陪诊员档案">
      <el-table-column label="陪诊员" min-width="150">
        <template #default="{ row }"><strong>{{ row.realName }}</strong><small class="cell-secondary">{{ row.displayName || row.username }}</small></template>
      </el-table-column>
      <el-table-column prop="serviceArea" label="服务区域" min-width="120" />
      <el-table-column label="资质证书" min-width="155">
        <template #default="{ row }"><span>{{ row.certificateNo }}</span><div class="cell-secondary"><EvidencePhoto :path="row.certificatePhotoUrl" label="资质证书照片" /></div></template>
      </el-table-column>
      <el-table-column label="审核状态" min-width="100">
        <template #default="{ row }"><el-tag :type="statusTone(row.auditStatus)">{{ enumLabel(escortStatuses, row.auditStatus) }}</el-tag></template>
      </el-table-column>
      <el-table-column label="服务记录" min-width="135">
        <template #default="{ row }">{{ row.completedOrders }} 单<small class="cell-secondary">评分 {{ row.ratingCount ? row.ratingAvg : '—' }}（{{ row.ratingCount }} 条）</small></template>
      </el-table-column>
      <el-table-column label="审核时间" min-width="165">
        <template #default="{ row }">{{ dateTime(row.auditedAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="90">
        <template #default="{ row }"><el-button type="primary" link @click="openAudit(row)">审核</el-button></template>
      </el-table-column>
    </el-table>
    <div class="pagination"><el-pagination v-model:current-page="page" :page-size="size" :total="total" layout="total, prev, pager, next" /></div>
  </section>
  <el-dialog v-model="showDialog" title="审核陪诊员资质" width="min(520px, 92vw)" :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving">
    <div v-if="selected" class="record-summary">
      <strong>{{ selected.realName }} · {{ selected.idCardMasked }}</strong>
      <span>证书编号：{{ selected.certificateNo }}</span>
      <EvidencePhoto :path="selected.certificatePhotoUrl" label="资质证书照片" />
    </div>
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="审核结论" for="audit-status" required>
        <el-select id="audit-status" v-model="form.auditStatus" @change="blacklistConfirmed = false">
          <el-option v-for="value in (['APPROVED', 'REJECTED', 'BLACKLISTED'] as const)" :key="value" :value="value" :label="escortStatuses[value]" />
        </el-select>
      </el-form-item>
      <el-form-item label="审核备注" for="audit-remark">
        <el-input id="audit-remark" v-model="form.auditRemark" type="textarea" :rows="3" maxlength="500" show-word-limit />
      </el-form-item>
      <template v-if="form.auditStatus === 'BLACKLISTED'">
        <el-alert type="warning" title="拉黑后，该陪诊员将无法接单。请确认档案与审核依据。" :closable="false" show-icon />
        <el-checkbox v-model="blacklistConfirmed">已核对，确认拉黑该陪诊员</el-checkbox>
      </template>
      <el-alert v-if="saveError" :title="saveError" type="error" :closable="false" show-icon />
      <div class="dialog-actions"><el-button :disabled="saving" @click="showDialog = false">取消</el-button><el-button type="primary" native-type="submit" :loading="saving" :disabled="form.auditStatus === 'BLACKLISTED' && !blacklistConfirmed">保存结论</el-button></div>
    </el-form>
  </el-dialog>
</template>
