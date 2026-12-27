<script setup lang="ts">
import { compliance } from '../utils/catalog'
import { useElderMode } from '../stores/elderMode'

defineProps<{ title: string; hint: string; eyebrow?: string }>()
const elderMode = useElderMode()
</script>

<template>
  <view :class="['screen-shell', { 'elder-mode': elderMode.enabled }]">
    <view class="screen">
      <view class="hero">
        <view class="row spread hero-topline"><text class="kicker">{{ eyebrow || '银发陪诊' }}</text><button class="mode-toggle" @click="elderMode.toggle">{{ elderMode.enabled ? '关怀大字：开' : '关怀大字：关' }}</button></view>
        <text class="title">{{ title }}</text>
        <text class="hint">{{ hint }}</text>
      </view>
      <slot />
      <text class="foot">{{ compliance }}</text>
    </view>
  </view>
</template>
