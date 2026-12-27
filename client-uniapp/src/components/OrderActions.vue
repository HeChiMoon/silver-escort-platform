<script setup lang="ts">
import { computed, ref } from 'vue'
import type { OrderDetail } from '../api/models'
import type { forOrder } from '../api/services'
import { activeOrder } from '../utils/catalog'
import { ApiError, errorText } from '../utils/envelope'
import { confirmAction, notify } from '../utils/ui'

const props = defineProps<{ api: ReturnType<typeof forOrder>; order: OrderDetail; escort: boolean }>()
const emit = defineEmits<{ changed: [value: OrderDetail] }>()
const busy = ref(false)
const error = ref('')
const cancelReason = ref('')
const disputeReason = ref('')
const comment = ref('')
const score = ref(5)
const canCancel = computed(() => !props.escort && ['PENDING', 'ACCEPTED'].includes(props.order.status))
const canComplete = computed(() => props.order.status === 'IN_SERVICE' || props.order.status === 'DISPUTED')
const canRate = computed(() => !props.escort && props.order.status === 'COMPLETED' && !props.order.ratingScore)
const canDispute = computed(() => activeOrder(props.order.status))

async function run(action: () => Promise<OrderDetail>, message: string) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try { emit('changed', await action()); notify(message) }
  catch (cause) {
    error.value = errorText(cause)
    if (cause instanceof ApiError && cause.code === 40904) uni.showModal({ title: '有物件未归还', content: error.value, showCancel: false })
  } finally { busy.value = false }
}

async function complete() {
  if (await confirmAction('确认完成订单', '请确认陪诊服务已结束，重要物件均已交还。')) void run(props.api.complete, '订单已完成')
}
async function cancel() {
  if (await confirmAction('取消订单', '确定取消此预约吗？')) void run(() => props.api.cancel(cancelReason.value.trim()), '订单已取消')
}
async function dispute() {
  if (!disputeReason.value.trim()) { error.value = '请填写纠纷原因'; return }
  if (await confirmAction('发起纠纷', '提交后订单将进入纠纷处理流程。')) void run(() => props.api.dispute(disputeReason.value.trim()), '纠纷已提交')
}
</script>

<template>
  <view class="panel stack">
    <text class="heading">订单操作</text>
    <text v-if="error" class="notice warning">{{ error }}</text>
    <text v-if="order.cancelReason" class="hint">取消原因：{{ order.cancelReason }}</text>
    <text v-if="order.disputeReason" class="hint">纠纷原因：{{ order.disputeReason }}</text>
    <text v-if="order.disputeResolution" class="hint">处理结果：{{ order.disputeResolution }}</text>
    <text v-if="order.ratingScore">家属评价：{{ order.ratingScore }} / 5 星 {{ order.ratingComment }}</text>
    <button v-if="canComplete" class="act" :disabled="busy" @click="complete">确认完成订单</button>
    <view v-if="canRate" class="stack divider">
      <text class="subheading">给本次服务评分</text>
      <view class="row"><button v-for="value in 5" :key="value" :class="['act', { soft: score !== value }]" @click="score = value">{{ value }} 星</button></view>
      <label class="field">评价（选填）<textarea v-model="comment" class="textarea" maxlength="500" /></label>
      <button class="act soft" :disabled="busy" @click="run(() => api.rate(score, comment.trim()), '评价已提交')">提交评价</button>
    </view>
    <view v-if="canCancel" class="stack divider">
      <label class="field">取消原因（选填）<textarea v-model="cancelReason" class="textarea" maxlength="500" /></label>
      <button class="act danger" :disabled="busy" @click="cancel">取消预约</button>
    </view>
    <view v-if="canDispute" class="stack divider">
      <label class="field">纠纷原因<textarea v-model="disputeReason" class="textarea" maxlength="500" placeholder="请简要说明发生的情况" /></label>
      <button class="act danger" :disabled="busy" @click="dispute">发起纠纷</button>
    </view>
    <text v-if="!canComplete && !canCancel && !canRate && !canDispute && !order.ratingScore" class="hint">当前没有可执行的订单操作。</text>
  </view>
</template>
