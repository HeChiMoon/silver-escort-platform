<script setup lang=ts>
import { onScopeDispose, ref, watch } from 'vue'
import { useSessionStore } from '../stores/session'
import { extractManagedFileName, fileTicketUrl } from '../utils/authenticated-url'
import { fileTicket } from '../utils/ticket-cache'

const props = withDefaults(defineProps<{ path?: string | null; label?: string }>(), { label: '凭证照片' })
const session = useSessionStore()
const resolvedUrl = ref('')
const loading = ref(false)
let requestId = 0

watch([() => props.path, () => session.token], async ([path, token]) => {
  const current = ++requestId
  resolvedUrl.value = ''
  const fileName = path ? extractManagedFileName(path) : null
  if (!fileName || !token) {
    loading.value = false
    return
  }
  loading.value = true
  try {
    const ticket = await fileTicket(fileName, token)
    if (current === requestId) resolvedUrl.value = fileTicketUrl(fileName, ticket)
  } catch {
    if (current === requestId) resolvedUrl.value = ''
  } finally {
    if (current === requestId) loading.value = false
  }
}, { immediate: true })

onScopeDispose(() => { requestId += 1 })
</script>

<template>
  <img v-if=resolvedUrl class=evidence-photo :src=resolvedUrl :alt=label />
  <span v-else class=muted>{{ loading ? '正在加载照片' : '无照片' }}</span>
</template>
