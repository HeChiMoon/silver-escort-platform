<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { Milestone, MilestoneType, OrderStatus, Upload } from '../api/models'
import type { forOrder } from '../api/services'
import { protectedPhoto } from '../api/http'
import { dateTime, milestoneLabel, milestep } from '../utils/catalog'
import type { SyncMode } from '../utils/progressSync'
import { errorText } from '../utils/envelope'
import PhotoField from './PhotoField.vue'

const props = defineProps<{ api: ReturnType<typeof forOrder>; escort: boolean; milestones: Milestone[]; status: OrderStatus; mode?: SyncMode; syncError: string }>()
const emit = defineEmits<{ checked: [value: Milestone] }>()
const remaining = computed(() => milestep(props.status, props.milestones.map(row => row.milestoneType)))
const selected = ref<MilestoneType>()
const remark = ref('')
const photo = ref<Upload>()
const uploading = ref(false)
const busy = ref(false)
const error = ref('')
watch(remaining, values => { if (!selected.value || !values.includes(selected.value)) selected.value = values[0] }, { immediate: true })

async function checkIn() {
  if (!selected.value || !photo.value || busy.value || uploading.value) return
  busy.value = true
  error.value = ''
  try {
    const saved = await props.api.checkIn({ milestoneType: selected.value, remark: remark.value.trim(), photoUrl: photo.value.url, photoSha256: photo.value.sha256 })
    remark.value = ''
    photo.value = undefined
    emit('checked', saved)
  } catch (cause) { error.value = errorText(cause) } finally { busy.value = false }
}
</script>

<template>
  <view class="panel stack">
    <view class="row spread"><text class="subheading">履约时间轴</text><text class="pill">{{ mode === 'sse' ? '● SSE 实时同步' : mode === 'poll' ? '● 增量轮询同步' : '◷ 正在连接' }}</text></view>
    <text v-if="syncError" class="hint">进度同步暂不可用：{{ syncError }}</text>
    <text v-if="!milestones.length" class="hint">尚未记录履约节点。</text>
    <view v-for="row in milestones" :key="row.id" class="stack divider milestone-row"><text class="timeline-dot">✓</text>
      <view class="row spread"><text class="subheading">{{ milestoneLabel[row.milestoneType] }}</text><text>{{ dateTime(row.occurredAt) }}</text></view>
      <text v-if="row.actorDisplayName || row.remark" class="hint">{{ row.actorDisplayName }} {{ row.remark }}</text>
      <image v-if="protectedPhoto(row.photoUrl)" :src="protectedPhoto(row.photoUrl)" class="photo" mode="aspectFit" />
      <text v-if="row.photoSha256" class="hash">🔒 SHA-256 存证指纹：{{ row.photoSha256 }}</text>
    </view>
    <view v-if="escort && remaining.length" class="stack divider">
      <text class="subheading">节点打卡</text>
      <view class="row"><button v-for="value in remaining" :key="value" :class="['act', { soft: selected !== value }]" @click="selected = value">{{ milestoneLabel[value] }}</button></view>
      <label class="field">备注（选填）<textarea v-model="remark" class="textarea" maxlength="500" /></label>
      <PhotoField v-model="photo" label="上传打卡照片" :disabled="busy" @uploading="uploading = $event" />
      <text v-if="error" class="notice warning">{{ error }}</text>
      <button class="act" :disabled="busy || uploading || !photo" @click="checkIn">提交打卡</button>
    </view>
  </view>
</template>

