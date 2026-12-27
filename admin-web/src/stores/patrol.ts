import { ref } from 'vue'
import { defineStore } from 'pinia'
import { ElMessage } from 'element-plus'
import { runPatrol } from '../api/admin'
import { errorText } from '../api/response'
import type { PatrolSummary } from '../types/admin'
import { useSessionStore } from './session'

export const usePatrolStore = defineStore('patrol', () => {
  const running = ref(false)
  const latest = ref<PatrolSummary | null>(null)
  const revision = ref(0)
  const session = useSessionStore()

  async function run() {
    if (running.value || !session.token) return
    const token = session.token
    running.value = true
    try {
      const result = await runPatrol()
      if (session.token !== token) return
      latest.value = result
      revision.value++
      ElMessage.success(`巡检完成，新增 ${result.totalCreated} 条告警`)
    } catch (error) {
      if (session.token === token) ElMessage.error(errorText(error))
    } finally {
      running.value = false
    }
  }

  function reset() {
    latest.value = null
  }

  return { running, latest, revision, run, reset }
})
