<script setup lang="ts">
import { reactive, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { choosePhoto, uploadPhoto } from '../../api/http'
import { escortApi } from '../../api/services'
import type { EscortInput, EscortProfile } from '../../api/models'
import Screen from '../../components/Screen.vue'
import ProtectedImage from '../../components/ProtectedImage.vue'
import RoleNav from '../../components/RoleNav.vue'
import { sessionFor } from '../../stores/session'
import { auditLabel } from '../../utils/catalog'
import { ApiError, errorText } from '../../utils/envelope'
import { notify } from '../../utils/ui'

const profile = ref<EscortProfile>()
const busy = ref(false)
const error = ref('')
const loaded = ref(false)
const form = reactive<EscortInput>({ realName: '', idCardNo: '', certificateNo: '', certificatePhotoUrl: '', serviceArea: '杭州' })


function apply(value: EscortProfile) {
  profile.value = value
  Object.assign(form, { realName: value.realName, idCardNo: '', certificateNo: value.certificateNo,
    certificatePhotoUrl: value.certificatePhotoUrl ?? '', serviceArea: value.serviceArea })
}

async function load() {
  if (!sessionFor('ESCORT')) return
  error.value = ''
  try { apply(await escortApi.profile()); loaded.value = true }
  catch (cause) {
    if (cause instanceof ApiError && cause.code === 40400) loaded.value = true
    else error.value = errorText(cause)
  }
}
onShow(load)

async function run(action: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try { await action() } catch (cause) { error.value = errorText(cause) } finally { busy.value = false }
}

const attach = () => run(async () => {
  const path = await choosePhoto()
  if (path) form.certificatePhotoUrl = (await uploadPhoto(path)).url
})

const submit = () => run(async () => {
  const payload = { realName: form.realName.trim(), idCardNo: form.idCardNo.trim(), certificateNo: form.certificateNo.trim(),
    certificatePhotoUrl: form.certificatePhotoUrl, serviceArea: form.serviceArea.trim() }
  if (!payload.realName || payload.idCardNo.length < 6 || !payload.certificateNo || !payload.serviceArea || !payload.certificatePhotoUrl) {
    throw new Error('请填写完整资质资料并上传证书照片')
  }
  apply(await escortApi.submit(payload))
  notify('资质已提交审核')
})
</script>

<template>
  <Screen title="资质认证" eyebrow="陪诊员端 · 服务资质" hint="审核通过后才能承接订单，请提供真实资质资料。">
    <RoleNav role="ESCORT" active="profile" />
    <view v-if="loaded" class="notice seal-card">
      <text class="subheading">{{ profile ? `✓ ${auditLabel[profile.auditStatus]}` : '◷ 尚未提交资质' }}</text>
      <text v-if="profile?.idCardMasked" class="hint">证件号：{{ profile.idCardMasked }}</text>
      <text v-if="profile?.auditRemark" class="hint">审核说明：{{ profile.auditRemark }}</text>
    </view>
    <view v-if="error" class="notice warning">{{ error }} <button v-if="!loaded" class="act quiet" @click="load">重试</button></view>
    <view v-if="loaded" class="panel stack">
      <text class="heading">{{ profile ? '当前资料' : '提交资料' }}</text>
      <label class="field">真实姓名<input v-model="form.realName" class="input" maxlength="64" :disabled="busy || profile?.auditStatus === 'BLACKLISTED'" /></label>
      <label class="field">证件号码<input v-model="form.idCardNo" class="input" password maxlength="32" placeholder="提交时重新填写" :disabled="busy || profile?.auditStatus === 'BLACKLISTED'" /></label>
      <label class="field">证书编号<input v-model="form.certificateNo" class="input" maxlength="64" :disabled="busy || profile?.auditStatus === 'BLACKLISTED'" /></label>
      <label class="field">服务区域<input v-model="form.serviceArea" class="input" maxlength="128" :disabled="busy || profile?.auditStatus === 'BLACKLISTED'" /></label>
      <ProtectedImage :src="form.certificatePhotoUrl" class="photo" mode="aspectFit" />
      <button class="act soft" :disabled="busy || profile?.auditStatus === 'BLACKLISTED'" @click="attach">{{ form.certificatePhotoUrl ? '更换证书照片' : '上传证书照片' }}</button>
      <text v-if="profile?.auditStatus === 'APPROVED'" class="hint">重新提交资料后需再次审核。</text>
      <button class="act" :disabled="busy || profile?.auditStatus === 'BLACKLISTED'" @click="submit">提交审核</button>
    </view>
  </Screen>
</template>


