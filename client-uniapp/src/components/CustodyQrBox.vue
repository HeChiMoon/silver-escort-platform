<script setup lang="ts">
import { computed } from 'vue'
import { buildCustodyQrPayload, custodyQrMatrix, type CustodyKind } from '../utils/custodyQr'
const props = defineProps<{ orderId: number; itemId: number; kind: CustodyKind; code: string }>()
const matrix = computed(() => custodyQrMatrix(buildCustodyQrPayload(props.orderId, props.itemId, props.kind, props.code)))
</script>
<template>
  <view class="qr-box">
    <view class="qr-grid">
      <view v-for="(row, rowIndex) in matrix" :key="rowIndex" class="qr-row"><view v-for="(dark, columnIndex) in row" :key="columnIndex" :class="['qr-module', { dark } ]" /></view>
    </view>
    <text class="code">{{ code }}</text>
  </view>
</template>
