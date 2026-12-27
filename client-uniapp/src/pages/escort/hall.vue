<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { authApi, orderApi } from '../../api/services'
import type { AuditStatus, HallOrder, PageResult } from '../../api/models'
import Screen from '../../components/Screen.vue'
import RoleNav from '../../components/RoleNav.vue'
import { sessionFor } from '../../stores/session'
import { auditLabel, dateTime, money } from '../../utils/catalog'
import { ApiError, errorText } from '../../utils/envelope'
import { notify, openOrder } from '../../utils/ui'

const audit = ref<AuditStatus | null>(null)
const loaded = ref(false)
const busy = ref(false)
const grabbing = ref<number>()
const result = ref<PageResult<HallOrder>>()
const error = ref('')
const profile = () => uni.redirectTo({ url: '/pages/escort/profile' })

async function load(page = 1, preserveError = false) {
  if (busy.value || !sessionFor('ESCORT')) return
  busy.value = true
  if (!preserveError) error.value = ''
  try {
    audit.value = (await authApi.me()).escortAuditStatus
    loaded.value = true
    if (audit.value !== 'APPROVED') { result.value = undefined; return }
    const fetched = await orderApi.hall(page, 10)
    result.value = fetched.records.length || page === 1 ? fetched : await orderApi.hall(page - 1, 10)
  } catch (cause) {
    if (cause instanceof ApiError && [40302, 40303].includes(cause.code)) {
      result.value = undefined
      audit.value = cause.code === 40303 ? 'BLACKLISTED' : 'PENDING'
    }
    if (!preserveError) error.value = errorText(cause)
  } finally { busy.value = false }
}
onShow(() => { void load() })

async function grab(id: number) {
  if (grabbing.value || busy.value) return
  grabbing.value = id
  error.value = ''
  try {
    const order = await orderApi.grab(id)
    notify('接单成功')
    openOrder(order.orderId)
  } catch (cause) {
    error.value = errorText(cause)
    if (cause instanceof ApiError && [40902, 40302, 40303].includes(cause.code)) {
      if (cause.code === 40902 && result.value) result.value.records = result.value.records.filter(order => order.orderId !== id)
      else { audit.value = cause.code === 40303 ? 'BLACKLISTED' : 'PENDING'; result.value = undefined }
      await load(result.value?.page ?? 1, true)
      uni.showToast({ title: cause.code === 40902 ? '订单已被接走' : cause.message, icon: 'none' })
    }
  } finally { grabbing.value = undefined }
}
</script>

<template>
  <Screen title="抢单大厅" eyebrow="陪诊员端 · 杭州服务" hint="接单前仅展示脱敏的老人照护信息。">
    <RoleNav role="ESCORT" active="hall" />
    <view v-if="loaded" :class="['notice audit-banner', { warning: audit !== 'APPROVED' }]">
      <text class="subheading">{{ audit === 'APPROVED' ? '✓ 资质已通过' : audit === 'PENDING' ? '◷ 资质审核中' : '! 资质暂不可接单' }}</text>
      <text class="hint">{{ audit === 'APPROVED' ? '您可以查看并承接待服务订单。' : '只有资质通过审核后才能抢单。' }}</text>
      <button v-if="audit !== 'APPROVED'" class="act quiet" @click="profile">查看资质认证</button>
    </view>
    <view v-if="error" class="notice warning">{{ error }} <button class="act quiet" @click="load()">刷新大厅</button></view>
    <view v-else-if="busy && !result" class="notice">正在读取大厅…</view>
    <view v-else-if="result && !result.records.length" class="notice">暂无可抢订单 <button class="act quiet" @click="load()">刷新</button></view>
    <view v-for="order in result?.records" :key="order.orderId" class="panel stack grab-card">
      <view class="row spread"><text class="subheading">{{ order.hospitalName }}</text><text class="pill">{{ order.packageDisplayName }}</text></view>
      <text>{{ order.departmentName || '科室未填写' }} · {{ dateTime(order.appointmentTime) }}</text>
      <text class="hint">◉ 老人：{{ order.elderAge ? `${order.elderAge} 岁` : '年龄未显示' }} · {{ order.elderPhoneMasked || '未留电话' }}</text>
      <text v-if="order.careTags" class="hint">照护标签：{{ order.careTags }}</text>
      <text v-if="order.mobilityNote" class="hint">行动说明：{{ order.mobilityNote }}</text>
      <view class="row spread"><text class="price">{{ money(order.baseAmount) }}</text><button class="act wide" :disabled="busy || !!grabbing" @click="grab(order.orderId)">立即抢单</button></view>
    </view>
    <view v-if="result && result.pages > 1" class="row spread">
      <button class="act quiet" :disabled="busy || !!grabbing || result.page <= 1" @click="load(result.page - 1)">上一页</button>
      <text>{{ result.page }} / {{ result.pages }} · 共 {{ result.total }} 单</text>
      <button class="act quiet" :disabled="busy || !!grabbing || result.page >= result.pages" @click="load(result.page + 1)">下一页</button>
    </view>
  </Screen>
</template>

