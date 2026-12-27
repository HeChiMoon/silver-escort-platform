<script setup lang="ts">
import { ref, watch } from 'vue'
import type { OrderStatus, OrderSummary, PageResult } from '../api/models'
import { orderApi } from '../api/services'
import { dateTime, money, orderLabel } from '../utils/catalog'
import { errorText } from '../utils/envelope'
import { openOrder } from '../utils/ui'

const props = defineProps<{ revision: number }>()
const status = ref<OrderStatus>()
const statuses = Object.keys(orderLabel) as OrderStatus[]
const result = ref<PageResult<OrderSummary>>()
const busy = ref(false)
const error = ref('')
let requestVersion = 0

async function load(page = 1) {
  const version = ++requestVersion
  busy.value = true
  error.value = ''
  try {
    const response = await orderApi.list(page, 10, status.value)
    if (version === requestVersion) result.value = response
  } catch (cause) {
    if (version === requestVersion) error.value = errorText(cause)
  } finally {
    if (version === requestVersion) busy.value = false
  }
}
function filter(value?: OrderStatus) {
  status.value = value
  result.value = undefined
  void load()
}
watch(() => props.revision, revision => { if (revision) void load() }, { immediate: true })
</script>

<template>
  <view v-if="revision">
    <view class="panel row">
      <button :class="['act', { soft: status }]" @click="filter()">全部</button>
      <button v-for="value in statuses" :key="value" :class="['act', { soft: status !== value }]" @click="filter(value)">{{ `◉ ${orderLabel[value]}` }}</button>
    </view>
    <view v-if="error" class="notice warning">{{ error }} <button class="act quiet" @click="load()">重试</button></view>
    <view v-else-if="busy && !result" class="notice">正在读取订单…</view>
    <view v-else-if="result && !result.records.length" class="notice">暂无符合条件的订单</view>
    <view v-for="order in result?.records" :key="order.orderId" class="panel stack order-card">
      <view class="row spread"><text class="subheading">{{ order.hospitalName }}</text><text class="pill">{{ `◉ ${orderLabel[order.status]}` }}</text></view>
      <text>{{ order.departmentName || '科室未填写' }} · {{ order.packageDisplayName }}</text>
      <text class="hint">预约：{{ dateTime(order.appointmentTime) }}</text>
      <text class="hint">老人：{{ order.elderName || '未显示' }} · {{ order.elderPhoneMasked || '未留电话' }}</text>
      <view class="row spread"><text class="price">{{ money(order.totalAmount) }}</text><button class="act soft" @click="openOrder(order.orderId)">查看详情</button></view>
    </view>
    <view v-if="result && result.pages > 1" class="row spread">
      <button class="act quiet" :disabled="busy || result.page <= 1" @click="load(result.page - 1)">上一页</button>
      <text>{{ result.page }} / {{ result.pages }} · 共 {{ result.total }} 单</text>
      <button class="act quiet" :disabled="busy || result.page >= result.pages" @click="load(result.page + 1)">下一页</button>
    </view>
  </view>
</template>

