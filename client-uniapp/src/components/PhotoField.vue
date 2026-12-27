<script setup lang="ts">
import { computed, ref } from 'vue'
import { choosePhoto, protectedPhoto, uploadPhoto } from '../api/http'
import type { Upload } from '../api/models'
import { errorText } from '../utils/envelope'

const props = defineProps<{ modelValue?: Upload; label: string; disabled?: boolean }>()
const emit = defineEmits<{ 'update:modelValue': [value: Upload | undefined]; uploading: [value: boolean] }>()
const busy = ref(false)
const error = ref('')
const preview = computed(() => protectedPhoto(props.modelValue?.url))

async function attach() {
  if (busy.value || props.disabled) return
  busy.value = true
  error.value = ''
  emit('uploading', true)
  try {
    const path = await choosePhoto()
    if (path) emit('update:modelValue', await uploadPhoto(path))
  } catch (cause) { error.value = errorText(cause) }
  finally { busy.value = false; emit('uploading', false) }
}
</script>

<template>
  <view class="stack">
    <image v-if="preview" class="photo" :src="preview" mode="aspectFit" />
    <view class="row">
      <button class="act soft" :disabled="disabled || busy" @click="attach">{{ busy ? '正在处理…' : modelValue ? '更换照片' : label }}</button>
      <button v-if="modelValue" class="act quiet" :disabled="disabled || busy" @click="emit('update:modelValue', undefined)">移除照片</button>
    </view>
    <text v-if="error" class="hint">{{ error }}</text>
  </view>
</template>
