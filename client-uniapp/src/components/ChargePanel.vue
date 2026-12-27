<script setup lang="ts">
import { reactive, ref } from 'vue'
import type { ChargeStatus, ExtraCharge, Upload } from '../api/models'
import type { forOrder } from '../api/services'
import { protectedPhoto } from '../api/http'
import { money } from '../utils/catalog'
import { errorText } from '../utils/envelope'
import { notify } from '../utils/ui'
import PhotoField from './PhotoField.vue'

const props = defineProps<{ api: ReturnType<typeof forOrder>; escort: boolean; active: boolean; charges: ExtraCharge[] }>()
const emit = defineEmits<{ changed: [value: ExtraCharge] }>()
const labels: Record<ChargeStatus, string> = { PENDING: '待确认', APPROVED: '已同意', REJECTED: '已拒绝' }
const amount = ref('')
const reason = ref('')
const photo = ref<Upload>()
const uploading = ref(false)
const remarks = reactive<Record<number, string>>({})
const busy = ref(false)
const error = ref('')

async function run(action: () => Promise<ExtraCharge>, after: () => void, message: string) {
  if (busy.value || uploading.value) return
  error.value = ''
  busy.value = true
  try { emit('changed', await action()); after(); notify(message) }
  catch (cause) { error.value = errorText(cause); notify(error.value) } finally { busy.value = false }
}

function submit() {
  const raw = amount.value.trim()
  const value = Number(raw)
  if (!reason.value.trim() || !/^\d+(\.\d{1,2})?$/.test(raw) || value < 0.01 || value > 5000) {
    error.value = '请填写增项原因及 0.01–5000 元金额，最多两位小数'
    return
  }
  void run(() => props.api.submitCharge({ reason: reason.value.trim(), amount: value, evidencePhotoUrl: photo.value?.url }), () => {
    reason.value = ''; amount.value = ''; photo.value = undefined
  }, '已提交，等待家属确认')
}

function review(id: number, decision: 'approve' | 'reject') {
  void run(() => props.api.reviewCharge(id, decision, (remarks[id] || '').trim()), () => { delete remarks[id] }, decision === 'approve' ? '已同意增项' : '已拒绝增项')
}
</script>

<template>
  <view class="panel stack">
    <text class="heading">费用增项</text><view class="fee-strip"><text>基础 + 增项 = 总计</text><text class="hint">每笔增项都需家属确认</text></view>
    <text class="hint">仅家属确认同意的增项计入订单总金额。</text>
    <text v-if="error" class="notice warning">{{ error }}</text>
    <text v-if="!charges.length" class="hint">暂无增项。</text>
    <view v-for="charge in charges" :key="charge.id" class="stack divider">
      <view class="row spread"><text class="price">{{ money(charge.amount) }}</text><text class="pill">{{ charge.status === 'APPROVED' ? '✓ 已同意' : charge.status === 'REJECTED' ? '× 已拒绝' : '◷ 待确认' }}</text></view>
      <text>{{ charge.reason }}</text>
      <image v-if="protectedPhoto(charge.evidencePhotoUrl)" :src="protectedPhoto(charge.evidencePhotoUrl)" class="photo" mode="aspectFit" />
      <text v-if="charge.reviewRemark" class="hint">家属备注：{{ charge.reviewRemark }}</text>
      <view v-if="!escort && active && charge.status === 'PENDING'" class="stack">
        <label class="field">审批备注（选填）<input v-model="remarks[charge.id]" class="input" maxlength="500" /></label>
        <view class="row">
          <button class="act" :disabled="busy" @click="review(charge.id, 'approve')">同意 {{ money(charge.amount) }}</button>
          <button class="act danger" :disabled="busy" @click="review(charge.id, 'reject')">拒绝</button>
        </view>
      </view>
    </view>
    <view v-if="escort && active" class="stack divider">
      <text class="subheading">申请费用增项</text>
      <label class="field">增项原因<textarea v-model="reason" class="textarea" maxlength="500" /></label>
      <label class="field">金额（元）<input v-model="amount" class="input" type="digit" maxlength="7" placeholder="如：20.00" /></label>
      <PhotoField v-model="photo" label="上传凭证（选填）" :disabled="busy" @uploading="uploading = $event" />
      <button class="act" :disabled="busy || uploading" @click="submit">提交增项</button>
    </view>
  </view>
</template>

