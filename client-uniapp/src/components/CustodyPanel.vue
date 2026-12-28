<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import type { ChainResult, CustodyItem, CustodyType, Upload } from '../api/models'
import type { forOrder } from '../api/services'
import { isWeixin } from '../api/http'
import { custodyLabel, custodyStatus, dateTime } from '../utils/catalog'
import { errorText } from '../utils/envelope'
import { isCustodyCode, scanCode } from '../utils/scan'
import { parseCustodyQrPayload } from '../utils/custodyQr'
import CustodyQrBox from './CustodyQrBox.vue'
import { notify } from '../utils/ui'
import PhotoField from './PhotoField.vue'

const props = defineProps<{ api: ReturnType<typeof forOrder>; escort: boolean; active: boolean; items: CustodyItem[] }>()
const emit = defineEmits<{ changed: [item: CustodyItem] }>()
const types = Object.keys(custodyLabel) as CustodyType[]
const typeIndex = ref(0)
const name = ref('')
const description = ref('')
const photo = ref<Upload>()
const uploading = ref(false)
const busy = ref(false)
const verifying = ref(false)
const chain = ref<ChainResult>()
const error = ref('')
const verifyError = ref('')
const codes = reactive<Record<number, string>>({})
const revision = computed(() => props.items.map(item => `${item.id}:${item.version}`).join(','))
watch(revision, () => { chain.value = undefined })

async function apply(action: () => Promise<CustodyItem>, message: string, reset?: () => void) {
  if (busy.value || uploading.value) return
  busy.value = true
  error.value = ''
  try { emit('changed', await action()); reset?.(); notify(message) }
  catch (cause) { error.value = errorText(cause); notify(error.value) } finally { busy.value = false }
}

function register() {
  if (!name.value.trim()) { error.value = '请输入要登记的物件名称'; return }
  void apply(() => props.api.registerItem({ itemType: types[typeIndex.value], itemName: name.value.trim(), description: description.value.trim(),
    handoverPhotoUrl: photo.value?.url, handoverPhotoSha256: photo.value?.sha256 }), '物件已登记，请当面核对后交接', () => {
    name.value = ''; description.value = ''; photo.value = undefined
  })
}

function redeem(item: CustodyItem) {
  const code = (codes[item.id] || '').trim()
  if (!isCustodyCode(code)) { error.value = '请输入 6 位数字核销码'; notify(error.value); return }
  const handover = item.status === 'PENDING_HANDOVER'
  void apply(() => handover ? props.api.confirmHandover(item.id, { handoverCode: code })
    : props.api.confirmReturn(item.id, { returnCode: code }), handover ? '交接已确认' : '归还已确认', () => { delete codes[item.id] })
}

async function scan(id: number) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try { const value = await scanCode(); if (value) { const item = props.items.find(row => row.id === id); if (!item) return; const kind = item.status === 'PENDING_HANDOVER' ? 'handover' : 'return'; const parsed = parseCustodyQrPayload(value, item.orderId, item.id, kind); if (!parsed.ok) throw new Error(parsed.message); codes[id] = parsed.code } }
  catch (cause) { error.value = errorText(cause); notify(error.value) } finally { busy.value = false }
}

async function verify() {
  if (verifying.value) return
  verifying.value = true
  verifyError.value = ''
  chain.value = undefined
  const submitted = revision.value
  try {
    const result = await props.api.verify()
    if (revision.value === submitted) chain.value = result
    else verifyError.value = '物件记录刚刚更新，请重新校验'
  } catch (cause) { verifyError.value = errorText(cause) } finally { verifying.value = false }
}

const copy = (code: string) => uni.setClipboardData({ data: code })
</script>

<template>
  <view class="panel stack">
    <text class="heading">重要物件交接与归还</text><view class="seal-card"><text class="subheading">🔗 SHA-256 存证链一键验真</text><text class="hint">区块按前后哈希互锁，校验通过后显示可信印章。</text></view>
    <text class="hint">请当面核对物件后再输入核销码。核销码仅用于本次交还，不要公开转发。</text>
    <text v-if="error" class="notice warning">{{ error }}</text>
    <text v-if="!items.length" class="hint">暂无托管物件。</text>
    <view v-for="item in items" :key="item.id" class="stack divider">
      <view class="row spread"><text class="subheading">{{ item.itemName }} · {{ custodyLabel[item.itemType] }}</text><text class="pill">{{ item.status === 'PENDING_HANDOVER' ? '◷ 待交接' : item.status === 'IN_CUSTODY' ? '▣ 托管中' : '✓ 已归还' }}</text></view>
      <text v-if="item.description" class="hint">{{ item.description }}</text>
      <text v-if="item.handoverConfirmedAt" class="hint">交接：{{ dateTime(item.handoverConfirmedAt) }}</text>
      <text v-if="item.returnConfirmedAt" class="hint">归还：{{ dateTime(item.returnConfirmedAt) }}</text>
      <view v-if="escort && item.status === 'PENDING_HANDOVER'" class="stack">
        <text v-if="item.handoverCode" class="code">{{ item.handoverCode }}</text>
      <CustodyQrBox v-if="escort && item.handoverCode" :order-id="item.orderId" :item-id="item.id" kind="handover" :code="item.handoverCode" />
        <text v-if="item.handoverCodeExpiresAt" class="hint">交接码有效至 {{ dateTime(item.handoverCodeExpiresAt) }}</text>
        <view class="row">
          <button v-if="item.handoverCode" class="act quiet" @click="copy(item.handoverCode)">复制交接码</button>
          <button v-if="active" class="act soft" :disabled="busy || uploading" @click="apply(() => api.reissue(item.id), '新交接码已生成')">重发交接码</button>
        </view>
      </view>
      <view v-if="escort && item.status === 'IN_CUSTODY'" class="stack">
        <text v-if="item.returnCode" class="code">{{ item.returnCode }}</text>
      <CustodyQrBox v-if="escort && item.returnCode" :order-id="item.orderId" :item-id="item.id" kind="return" :code="item.returnCode" />
        <text v-if="item.returnCodeExpiresAt" class="hint">归还码有效至 {{ dateTime(item.returnCodeExpiresAt) }}</text>
        <view class="row">
          <button v-if="item.returnCode" class="act quiet" @click="copy(item.returnCode)">复制归还码</button>
          <button class="act soft" :disabled="busy || uploading" @click="apply(() => api.returnItem(item.id, {}), '归还码已生成')">{{ item.returnCode ? '重新申请归还' : '申请归还' }}</button>
        </view>
      </view>
      <view v-if="!escort && (item.status === 'PENDING_HANDOVER' || (item.status === 'IN_CUSTODY' && item.returnCodeExpiresAt))" class="stack">
        <label class="field">{{ item.status === 'PENDING_HANDOVER' ? '交接码' : '归还码' }}<input v-model="codes[item.id]" class="input" type="text" inputmode="numeric" maxlength="6" placeholder="输入 6 位数字" /></label>
        <view class="row">
          <button class="act quiet" :disabled="busy" @click="scan(item.id)">{{ isWeixin() ? '扫码填入' : '拍照识别二维码' }}</button>
          <button class="act" :disabled="busy" @click="redeem(item)">{{ item.status === 'PENDING_HANDOVER' ? '确认交接' : '确认归还' }}</button>
        </view>
      </view>
    </view>
    <view v-if="escort && active" class="stack divider">
      <text class="subheading">登记新物件</text>
      <picker :range="types.map(type => custodyLabel[type])" :value="typeIndex" @change="typeIndex = Number($event.detail.value)"><view class="act soft">物件类别：{{ custodyLabel[types[typeIndex]] }}</view></picker>
      <label class="field">物件名称<input v-model="name" class="input" maxlength="128" placeholder="如：医保卡" /></label>
      <label class="field">物件说明（选填）<textarea v-model="description" class="textarea" maxlength="500" /></label>
      <PhotoField v-model="photo" label="上传交接照片（选填）" :disabled="busy" @uploading="uploading = $event" />
      <button class="act" :disabled="busy || uploading" @click="register">登记并生成交接码</button>
    </view>
    <view class="stack divider">
      <button class="act soft" :disabled="verifying" @click="verify">一键校验 SHA-256 存证链</button>
      <text v-if="verifyError" class="notice warning">{{ verifyError }}</text>
      <view v-if="chain" :class="['notice', { warning: !chain.valid }]">
        <text class="subheading">{{ !chain.valid ? '✕ 校验未通过' : chain.totalBlocks ? '✓ 校验通过' : '◷ 暂无存证区块' }}</text>
        <text class="hint">区块链：#1 → #{{ chain.totalBlocks }}<span v-if="chain.brokenSeqNo"> · ✕ 异常区块 #{{ chain.brokenSeqNo }}</span></text>
        <text v-if="chain.reason" class="hint">{{ chain.reason }}</text>
      </view>
    </view>
  </view>
</template>

