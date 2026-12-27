<script setup lang="ts">
import { compliance } from '../utils/catalog'
defineProps<{ title: string; hint: string; eyebrow?: string }>()
</script>

<template>
  <view class="screen">
    <view class="hero">
      <text class="kicker">{{ eyebrow || '银发陪诊' }}</text>
      <text class="title">{{ title }}</text>
      <text class="hint">{{ hint }}</text>
    </view>
    <slot />
    <text class="foot">{{ compliance }}</text>
  </view>
</template>
