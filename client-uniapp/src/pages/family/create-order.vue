<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import Screen from '../../components/Screen.vue'
import RoleNav from '../../components/RoleNav.vue'
import { elderApi, orderApi } from '../../api/services'
import type { CreateOrder, Elder, PackageType } from '../../api/models'
import { sessionFor } from '../../stores/session'
import { hospitals, packages } from '../../utils/catalog'
import { errorText } from '../../utils/envelope'
import { orderAttempt } from '../../utils/idempotency'
import { notify, openOrder } from '../../utils/ui'

const elders = ref<Elder[]>([])
const elderId = ref<number>()
const hospital = ref(0)
const department = ref('')
const packageType = ref<PackageType>('HALF_DAY')
const date = ref('')
const time = ref('')
const note = ref('')
const busy = ref(false)
const error = ref('')
const loaded = ref(false)
let attempt: ReturnType<typeof orderAttempt> | undefined

async function load() {
  if (!sessionFor('FAMILY')) return
  try {
    elders.value = await elderApi.list()
    if (!elders.value.some(elder => elder.id === elderId.value)) elderId.value = elders.value[0]?.id
    loaded.value = true
  } catch (cause) { error.value = errorText(cause) }
}
onShow(load)
const openElders = () => uni.redirectTo({ url: '/pages/family/elders' })

async function create() {
  if (busy.value) return
  const appointmentTime = `${date.value}T${time.value}:00`
  if (!elderId.value || !department.value.trim() || !date.value || !time.value) {
    error.value = '请选择老人、填写科室并选择预约日期和时间'
    return
  }
  if (Date.parse(`${appointmentTime}+08:00`) <= Date.now()) { error.value = '请选择尚未开始的预约时间（北京时间）'; return }
  const { hospitalName, hospitalCampus } = hospitals[hospital.value]
  const payload: CreateOrder = { elderId: elderId.value, hospitalName, hospitalCampus, departmentName: department.value.trim(),
    packageType: packageType.value, appointmentTime, serviceNote: note.value.trim() }
  attempt = orderAttempt(payload, attempt)
  busy.value = true
  error.value = ''
  try {
    const order = await orderApi.create(payload, attempt.key)
    department.value = ''; date.value = ''; time.value = ''; note.value = ''; attempt = undefined
    notify('预约已提交')
    openOrder(order.orderId)
  } catch (cause) { error.value = errorText(cause) } finally { busy.value = false }
}
</script>

<template>
  <Screen title="预约下单" eyebrow="家属端 · 杭州预约" hint="选择老人、出诊院区与陪诊服务，预约时间使用北京时间。">
    <RoleNav role="FAMILY" active="create-order" />
    <view class="panel stack">
      <text class="heading">1. 选择老人</text>
      <view class="row"><button v-for="elder in elders" :key="elder.id" :class="['act', { soft: elderId !== elder.id }]" @click="elderId = elder.id">{{ elder.name }}</button></view>
      <button v-if="loaded && !elders.length" class="act soft" @click="openElders">先新增老人档案</button>
      <button v-if="!loaded && error" class="act soft" @click="load">重试读取老人档案</button>
    </view>
    <view class="panel stack">
      <text class="heading">2. 医院与时间</text>
      <view class="hospital-grid"><button v-for="(item, index) in hospitals" :key="item.label" :class="['act', { soft: hospital !== index }]" @click="hospital = index">{{ item.label }}</button></view>
      <label class="field">就诊科室<input v-model="department" class="input" maxlength="128" placeholder="如：眼科" /></label>
      <view class="grid">
        <picker mode="date" :value="date" @change="date = $event.detail.value"><view class="act soft">{{ date || '选择预约日期' }}</view></picker>
        <picker mode="time" :value="time" @change="time = $event.detail.value"><view class="act soft">{{ time || '选择预约时间' }}</view></picker>
      </view>
    </view>
    <view class="panel stack">
      <text class="heading">3. 服务套餐</text>
      <view class="package-grid"><button v-for="item in packages" :key="item.type" :class="['act', { soft: packageType !== item.type }]" @click="packageType = item.type">{{ item.label }} · ¥{{ item.price }}</button></view>
      <label class="field">服务备注（选填）<textarea v-model="note" class="textarea" maxlength="500" placeholder="如：需要在医院南门会合" /></label>
      <view v-if="error" class="notice warning">{{ error }}</view>
      <button class="act wide" :disabled="busy || !elders.length" @click="create">提交预约</button>
    </view>
  </Screen>
</template>


