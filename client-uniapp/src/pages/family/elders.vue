<script setup lang="ts">
import { reactive, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { elderApi } from '../../api/services'
import type { Elder } from '../../api/models'
import Screen from '../../components/Screen.vue'
import RoleNav from '../../components/RoleNav.vue'
import { sessionFor } from '../../stores/session'
import { careTags } from '../../utils/catalog'
import { errorText } from '../../utils/envelope'
import { confirmAction, notify } from '../../utils/ui'

const records = ref<Elder[]>([])
const selected = ref<number>()
const editing = ref(false)
const busy = ref(false)
const error = ref('')
const loaded = ref(false)
const blank = () => ({ name: '', age: '', phone: '', emergencyContactName: '', emergencyContactPhone: '', careTags: '', mobilityNote: '' })
const form = reactive(blank())

async function load() {
  error.value = ''
  try { records.value = await elderApi.list(); loaded.value = true } catch (cause) { error.value = errorText(cause) }
}
onShow(() => { if (sessionFor('FAMILY')) void load() })

function edit(elder?: Elder) {
  selected.value = elder?.id
  Object.assign(form, elder ? {
    name: elder.name, age: String(elder.age), phone: elder.phone, emergencyContactName: elder.emergencyContactName,
    emergencyContactPhone: elder.emergencyContactPhone, careTags: elder.careTags ?? '', mobilityNote: elder.mobilityNote ?? '',
  } : blank())
  editing.value = true
  error.value = ''
}

const tags = () => form.careTags.split(/[,，、]/).map(tag => tag.trim()).filter(Boolean)
function toggle(tag: string) {
  const current = tags()
  form.careTags = (current.includes(tag) ? current.filter(value => value !== tag) : [...current, tag]).join('、')
}

async function save() {
  if (busy.value) return
  const age = Number(form.age)
  const payload = {
    name: form.name.trim(), age, phone: form.phone.trim(), emergencyContactName: form.emergencyContactName.trim(),
    emergencyContactPhone: form.emergencyContactPhone.trim(), careTags: form.careTags.trim(), mobilityNote: form.mobilityNote.trim(),
  }
  if (!payload.name || !payload.phone || !payload.emergencyContactName || !payload.emergencyContactPhone || !Number.isInteger(age) || age < 1 || age > 130) {
    error.value = '请填写基本信息和紧急联系人，年龄应为 1–130 岁'
    return
  }
  busy.value = true
  error.value = ''
  try {
    await elderApi.save(payload, selected.value)
    editing.value = false
    Object.assign(form, blank())
    await load()
    notify('档案已保存')
  } catch (cause) { error.value = errorText(cause) } finally { busy.value = false }
}

async function remove(elder: Elder) {
  if (busy.value || !await confirmAction('删除老人档案', `确认删除「${elder.name}」的档案？`) || busy.value) return
  busy.value = true
  error.value = ''
  try { await elderApi.remove(elder.id); await load(); notify('档案已删除') }
  catch (cause) { error.value = errorText(cause) } finally { busy.value = false }
}
</script>

<template>
  <Screen title="老人档案" eyebrow="家属端 · 照护档案" hint="填写照护偏好，让陪诊员提前做好准备。">
    <RoleNav role="FAMILY" active="elders" />
    <view v-if="error" class="notice warning">{{ error }} <button v-if="!editing" class="act quiet" @click="load">刷新档案</button></view>
    <view v-if="editing" class="panel">
      <text class="heading">{{ selected ? '编辑档案' : '新增档案' }}</text>
      <label class="field">老人姓名<input v-model="form.name" class="input" maxlength="64" /></label>
      <label class="field">年龄（岁）<input v-model="form.age" class="input" type="number" maxlength="3" /></label>
      <label class="field">联系电话<input v-model="form.phone" class="input" type="text" inputmode="tel" maxlength="32" /></label>
      <label class="field">紧急联系人姓名<input v-model="form.emergencyContactName" class="input" maxlength="64" /></label>
      <label class="field">紧急联系人电话<input v-model="form.emergencyContactPhone" class="input" type="text" inputmode="tel" maxlength="32" /></label>
      <label class="field">照护标签<input v-model="form.careTags" class="input" maxlength="255" placeholder="可填写或点击下方标签" /></label>
      <view class="row">
        <button v-for="tag in careTags" :key="tag" :class="['act', { soft: !tags().includes(tag) }]" @click="toggle(tag)">{{ tag }}</button>
      </view>
      <label class="field divider">行动说明（选填）<textarea v-model="form.mobilityNote" class="textarea" maxlength="500" /></label>
      <view class="row"><button class="act" :disabled="busy" @click="save">保存档案</button><button class="act quiet" :disabled="busy" @click="editing = false; error = ''">取消</button></view>
    </view>
    <view v-else>
      <view class="panel"><button class="act wide" @click="edit()">＋ 新增老人档案</button></view>
      <view v-if="loaded && !records.length" class="notice">暂无档案。新增后即可预约陪诊。</view>
      <view v-for="elder in records" :key="elder.id" class="panel stack elder-card">
        <view class="row"><view class="avatar">{{ elder.name.slice(0, 1) }}</view><view><text class="subheading">{{ elder.name }} · {{ elder.age }} 岁</text><text class="hint">联系电话：{{ elder.phoneMasked }}</text></view></view>
        <view v-if="elder.careTags" class="row tag-row"><text v-for="tag in elder.careTags.split(/[、,，]/)" :key="tag" class="care-tag">♥ {{ tag }}</text></view>
        <text v-if="elder.mobilityNote" class="hint">{{ elder.mobilityNote }}</text>
        <view class="row"><button class="act soft" :disabled="busy" @click="edit(elder)">编辑</button><button class="act danger" :disabled="busy" @click="remove(elder)">删除</button></view>
      </view>
    </view>
  </Screen>
</template>

