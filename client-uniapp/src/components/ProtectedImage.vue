<script setup lang="ts">
import { ref, watch } from 'vue'
import { resolveProtectedPhoto } from '../api/http'
const props = defineProps<{ src?: string | null; class?: string; mode?: string }>()
const resolved = ref('')
let request = 0
async function load(value?: string | null) {
  const current = ++request
  try {
    const next = await resolveProtectedPhoto(value)
    if (current === request) resolved.value = next
  } catch {
    if (current === request) resolved.value = ''
  }
}
watch(() => props.src, load, { immediate: true })
</script>
<template><image v-if="resolved" :src="resolved" :class="props.class" :mode="props.mode" /></template>
