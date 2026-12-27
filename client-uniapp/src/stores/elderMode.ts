import { reactive } from 'vue'

let loaded = false

function readValue() {
  if (loaded) return
  loaded = true
  const value = uni.getStorageSync('silver.elderMode')
  state.enabled = value === true || value === 'true'
}

function toggle() {
  readValue()
  state.enabled = !state.enabled
  uni.setStorageSync('silver.elderMode', state.enabled)
}

const state = reactive({
  enabled: false,
  toggle,
})

export function useElderMode() {
  readValue()
  return state
}

export function resetElderModeForTest() {
  loaded = false
  state.enabled = false
}
