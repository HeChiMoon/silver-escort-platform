<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { arbitrateOrder, listDisputeEvidences } from '../api/orders'
import EvidencePhoto from './EvidencePhoto.vue'
import { errorText } from '../api/response'
import type { ArbitrateOrderRequest, OrderDetail } from '../types/orders'

const visible = defineModel<boolean>({ required: true })
const props = defineProps<{ order: OrderDetail | null }>()
const emit = defineEmits<{ saved: [orderId: number] }>()
const saving = ref(false)
const evidences = ref<Awaited<ReturnType<typeof listDisputeEvidences>>>([])
const evidenceLoading = ref(false)
const error = ref('')
const form = reactive<ArbitrateOrderRequest>({ targetStatus: 'COMPLETED', resolution: '', forceClose: false })

watch(visible, (open) => {
  if (!open) return
  Object.assign(form, { targetStatus: 'COMPLETED', resolution: '', forceClose: false })
  error.value = ''
  evidences.value = []
  if (props.order) {
    evidenceLoading.value = true
    void listDisputeEvidences(props.order.orderId).then((rows) => { evidences.value = rows }).catch((cause) => { error.value = errorText(cause) }).finally(() => { evidenceLoading.value = false })
  }
})

async function submit() {
  if (!props.order || props.order.status !== 'DISPUTED' || saving.value) return
  const resolution = form.resolution.trim()
  if (!resolution) {
    error.value = '请填写仲裁说明'
    return
  }
  const id = props.order.orderId
  saving.value = true
  error.value = ''
  try {
    await arbitrateOrder(id, { targetStatus: form.targetStatus, resolution, forceClose: form.targetStatus === 'COMPLETED' && form.forceClose })
    visible.value = false
    ElMessage.success('仲裁结果已保存')
    emit('saved', id)
  } catch (cause) {
    error.value = errorText(cause)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" title="订单纠纷仲裁" width="min(540px, 92vw)" append-to-body :close-on-click-modal="false" :close-on-press-escape="!saving" :show-close="!saving">
    <div v-if="order" class="record-summary"><strong>{{ order.orderNo }}</strong><span>纠纷原因：{{ order.disputeReason || '未填写' }}</span></div>
    <section class="evidence-records" v-loading="evidenceLoading"><h3>纠纷举证材料</h3><el-empty v-if="!evidenceLoading && evidences.length === 0" description="暂无举证材料" :image-size="48" /><article v-for="evidence in evidences" :key="evidence.id" class="evidence-record"><EvidencePhoto :path="evidence.photoUrl" label="纠纷举证照片" /><el-tag effect="plain">{{ evidence.photoSha256 }}</el-tag><p>{{ evidence.caption }}</p><small>{{ evidence.uploaderRole }}</small></article></section>
    <el-form label-position="top" @submit.prevent="submit">
      <el-form-item label="仲裁目标状态" for="target-status" required>
        <el-select id="target-status" v-model="form.targetStatus" @change="form.forceClose = false"><el-option label="已完成" value="COMPLETED" /><el-option label="已取消" value="CANCELLED" /></el-select>
      </el-form-item>
      <el-form-item label="仲裁说明" for="resolution" required><el-input id="resolution" v-model="form.resolution" type="textarea" :rows="4" maxlength="500" show-word-limit /></el-form-item>
      <div v-if="form.targetStatus === 'COMPLETED'">
        <el-checkbox v-model="form.forceClose">存在未归还物件时仍强制结单</el-checkbox>
        <el-alert v-if="form.forceClose" type="warning" title="强制结单将跳过物件归还检查，不会将物件标记为已归还。" show-icon :closable="false" />
      </div>
      <el-alert v-if="error" :title="error" type="error" show-icon :closable="false" />
      <div class="dialog-actions"><el-button :disabled="saving" @click="visible = false">取消</el-button><el-button type="primary" native-type="submit" :loading="saving" :disabled="order?.status !== 'DISPUTED'">确认仲裁</el-button></div>
    </el-form>
  </el-dialog>
</template>
