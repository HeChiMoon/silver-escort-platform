<script setup lang="ts">
import { computed } from 'vue'
import type { MobileRole } from '../api/models'
import { pinia, useSession } from '../stores/session'
import { useElderMode } from '../stores/elderMode'

const props = defineProps<{ role: MobileRole; active: string }>()
const elderMode = useElderMode()
const links = computed(() => props.role === 'FAMILY'
  ? [{ id: 'orders', label: '我的订单' }, { id: 'create-order', label: '预约下单' }, { id: 'elders', label: '老人档案' }]
  : [{ id: 'hall', label: '抢单大厅' }, { id: 'tasks', label: '我的任务' }, { id: 'profile', label: '资质认证' }])
function go(id: string) {
  if (id !== props.active) uni.redirectTo({ url: `/pages/${props.role.toLowerCase()}/${id}` })
}
function logout() {
  uni.showModal({ title: '退出登录', content: '确定退出当前账号？', success: result => {
    if (result.confirm) useSession(pinia).signOut()
  } })
}
</script>

<template>
  <view class="role-nav">
    <button v-for="link in links" :key="link.id" :class="['act', { soft: active !== link.id }]" @click="go(link.id)">{{ link.label }}</button>
    <button class="act quiet" @click="elderMode.toggle">{{ elderMode.enabled ? '大字已开' : '关怀大字' }}</button>
    <button class="act quiet" @click="logout">退出登录</button>
  </view>
</template>
