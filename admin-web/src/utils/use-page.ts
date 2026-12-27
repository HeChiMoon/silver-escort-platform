import { computed, ref, watch } from 'vue'
import type { PageQuery, PageResponse } from '../types/common'
import { useRequest } from './use-request'

export function usePage<T, TFilters extends object>(fetcher: (query: PageQuery & TFilters, signal: AbortSignal) => Promise<PageResponse<T>>, filters: () => TFilters) {
  const page = ref(1)
  const size = ref(20)
  const request = useRequest((signal) => fetcher({ ...filters(), page: page.value, size: size.value }, signal))
  const rows = computed(() => request.data.value?.records ?? [])
  const total = computed(() => request.data.value?.total ?? 0)

  async function reload() {
    await request.load()
    const result = request.data.value
    if (!request.error.value && result?.page === page.value && page.value > Math.max(1, result.pages)) {
      page.value = Math.max(1, result.pages)
    }
  }

  function applyFilters() {
    if (page.value === 1) void reload()
    else page.value = 1
  }

  watch(page, reload, { immediate: true })
  return { ...request, page, size, rows, total, reload, applyFilters }
}
