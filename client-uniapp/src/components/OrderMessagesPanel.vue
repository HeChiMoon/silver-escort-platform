<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue'
import type { forOrder } from '../api/services'
import type { OrderMessage, OrderMessageType, OrderStatus } from '../api/models'
import { errorText } from '../utils/envelope'
import { orderMessageTemplates } from '../utils/orderMessages'
const props = defineProps<{ api: ReturnType<typeof forOrder>; status: OrderStatus; refreshKey?: number }>()
const messages = ref<OrderMessage[]>([])
const content = ref('')
const busy = ref(false)
const error = ref('')
let timer: ReturnType<typeof setInterval> | undefined
let latest = 0
const templates = orderMessageTemplates
const disabled = () => ['COMPLETED', 'CANCELLED'].includes(props.status)
async function refresh() {
  try {
    const page = await props.api.listOrderMessages(latest)
    if (page.messages.length) messages.value = [...messages.value, ...page.messages.filter(item => !messages.value.some(row => row.id === item.id))].sort((a, b) => a.id - b.id)
    latest = Math.max(latest, page.latestMessageId, ...page.messages.map(item => item.id))
    error.value = ''
  } catch (cause) { error.value = errorText(cause) }
}
async function send(type: OrderMessageType = 'TEXT', value = content.value) {
  if (disabled() || busy.value || !value.trim()) return
  busy.value = true
  try { messages.value = [...messages.value, await props.api.postOrderMessage(type, value.trim())]; content.value = ''; await refresh() }
  catch (cause) { error.value = errorText(cause) }
  finally { busy.value = false }
}
function useTemplate(template: typeof templates[number]) { void send(template.type, template.text) }
watch(() => props.refreshKey, refresh)
onMounted(() => { void refresh(); timer = setInterval(() => { void refresh() }, 6000) })
onUnmounted(() => { if (timer) clearInterval(timer) })
</script>
<template>
  <view class="panel stack">
    <text class="heading">订单消息</text>
    <text v-if="error" class="notice warning">{{ error }}</text>
    <view class="row"><button v-for="template in templates" :key="template.text" class="pill-button" :disabled="disabled() || busy" @click="useTemplate(template)">{{ template.label }}</button></view>
    <view v-if="!messages.length" class="hint">暂无消息</view>
    <view v-for="message in messages" :key="message.id" class="message-row">
      <view class="row spread"><text class="pill">{{ message.messageType === 'CHECKLIST' ? '清单' : message.messageType === 'MEETUP' ? '集合' : '消息' }}</text><text class="hint">{{ message.senderDisplayName || '系统' }} · {{ message.createdAt }}</text></view>
      <text>{{ message.content }}</text>
    </view>
    <view class="row" v-if="!disabled()"><input v-model="content" class="input message-input" maxlength="500" placeholder="输入消息内容" :disabled="busy" /><button class="act" :disabled="busy || !content.trim()" @click="send()">发送</button></view>
  </view>
</template>
