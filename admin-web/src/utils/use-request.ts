import { onScopeDispose, ref, shallowRef } from 'vue'
import { errorText } from '../api/response'

export function useRequest<TArgs extends unknown[], TData>(fetcher: (signal: AbortSignal, ...args: TArgs) => Promise<TData>) {
  const data = shallowRef<TData | null>(null)
  const loading = ref(false)
  const error = ref('')
  let active: AbortController | undefined

  function cancel() {
    active?.abort()
    active = undefined
    loading.value = false
  }

  function reset() {
    cancel()
    data.value = null
    error.value = ''
  }

  async function load(...args: TArgs) {
    cancel()
    const controller = new AbortController()
    active = controller
    loading.value = true
    error.value = ''
    try {
      const result = await fetcher(controller.signal, ...args)
      if (controller === active) data.value = result
    } catch (cause) {
      if (controller === active) error.value = errorText(cause)
    } finally {
      if (controller === active) loading.value = false
    }
  }

  onScopeDispose(cancel)
  return { data, loading, error, load, reset }
}
