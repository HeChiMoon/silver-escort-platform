<script setup lang="ts">
import { computed } from 'vue'
import { useSessionStore } from '../stores/session'
import { authenticatedImageUrl } from '../utils/authenticated-url'

const props = withDefaults(defineProps<{ path?: string | null; label?: string }>(), { label: '凭证照片' })
const session = useSessionStore()
const src = computed(() => authenticatedImageUrl(props.path, session.token))
</script>

<template>
  <el-image v-if="src" class="evidence-photo" :src="src" :alt="label" :preview-src-list="[src]" fit="cover" preview-teleported>
    <template #error><span class="photo-fallback">加载失败</span></template>
  </el-image>
  <span v-else class="muted">无照片</span>
</template>
