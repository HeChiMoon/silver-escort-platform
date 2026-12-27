<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bell, Checked, Collection, DataAnalysis, Document, FirstAidKit, List, Refresh, Search, SwitchButton } from '@element-plus/icons-vue'
import { useSessionStore } from '../stores/session'
import { usePatrolStore } from '../stores/patrol'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const patrol = usePatrolStore()
const paletteOpen = ref(false)
const query = ref('')
const orderId = ref('')
const navigation = [
  { name: 'dashboard', label: '运营总览', icon: DataAnalysis, hint: '查看平台关键指标' },
  { name: 'escorts', label: '陪诊员审核', icon: Checked, hint: '审核资质与证件' },
  { name: 'orders', label: '订单与仲裁', icon: List, hint: '追踪履约与争议' },
  { name: 'custody', label: '物件存证验链', icon: Collection, hint: '校验 SHA-256 链' },
  { name: 'alerts', label: '超时告警中心', icon: Bell, hint: '处理异常告警' },
  { name: 'audit-logs', label: '操作审计日志', icon: Document, hint: '追踪管理员操作' },
]
const filteredNavigation = computed(() => {
  const value = query.value.trim().toLowerCase()
  return value ? navigation.filter((item) => `${item.label}${item.name}${item.hint}`.toLowerCase().includes(value)) : navigation
})

function togglePalette() {
  paletteOpen.value = !paletteOpen.value
  if (!paletteOpen.value) query.value = ''
}

function jump(name: string) {
  paletteOpen.value = false
  query.value = ''
  void router.push({ name })
}

function jumpOrder() {
  const value = orderId.value.trim()
  if (!/^\d+$/.test(value)) return
  paletteOpen.value = false
  orderId.value = ''
  void router.push({ name: 'custody', query: { orderId: value } })
}

function handleKeydown(event: KeyboardEvent) {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    togglePalette()
  }
  if (event.key === 'Escape') paletteOpen.value = false
}

watch(() => session.token, (token) => {
  if (token) return
  patrol.reset()
  void router.replace({ name: 'login' })
})
onMounted(() => window.addEventListener('keydown', handleKeydown))
onUnmounted(() => window.removeEventListener('keydown', handleKeydown))
</script>

<template>
  <div class="admin-shell">
    <aside class="sidebar">
      <RouterLink class="brand" :to="{ name: 'dashboard' }">
        <span class="brand-mark"><el-icon :size="22"><FirstAidKit /></el-icon></span>
        <span><strong>银发陪诊</strong><small>履约运营管理台</small></span>
      </RouterLink>
      <p class="nav-caption">平台运营</p>
      <nav class="nav-links" aria-label="运营管理导航">
        <RouterLink v-for="item in navigation" :key="item.name" :to="{ name: item.name }" class="nav-link">
          <el-icon :size="18"><component :is="item.icon" /></el-icon>{{ item.label }}
        </RouterLink>
      </nav>
      <div class="sidebar-footer"><span class="status-dot" />平台服务正常 · 杭州</div>
    </aside>
    <div class="workspace">
      <header class="topbar">
        <div class="breadcrumb"><span>工作台</span><span aria-hidden="true">/</span><strong>{{ route.meta.title }}</strong></div>
        <div class="actions">
          <el-button class="quick-jump-trigger" :icon="Search" @click="togglePalette">快速跳转 <kbd>⌘ K</kbd></el-button>
          <el-tag effect="plain" type="success" round>合规运营</el-tag>
          <el-button :icon="Refresh" :loading="patrol.running" @click="patrol.run">立即巡检</el-button>
          <span class="account-name">{{ session.user?.displayName || session.user?.username }}</span>
          <el-button :icon="SwitchButton" text @click="session.clear">退出</el-button>
        </div>
      </header>
      <main class="workspace-content">
        <div class="compliance"><el-icon><Checked /></el-icon>非临床陪诊履约追踪与医疗物件存证平台，不提供医疗诊断或代挂号</div>
        <RouterView />
      </main>
    </div>
    <el-dialog v-model="paletteOpen" title="Quick Jump" class="quick-jump" width="min(620px, 92vw)" :show-close="false" append-to-body>
      <el-input v-model="query" autofocus :prefix-icon="Search" placeholder="输入页面名称或订单 ID" @keyup.enter="jumpOrder" />
      <div class="quick-jump-list">
        <div v-for="item in filteredNavigation" :key="item.name" class="quick-jump-item" @click="jump(item.name)">
          <span><el-icon><component :is="item.icon" /></el-icon> {{ item.label }}</span><small>{{ item.hint }}</small>
        </div>
      </div>
      <div class="quick-order-row"><el-input v-model="orderId" inputmode="numeric" placeholder="输入订单 ID，直接打开存证验链" @keyup.enter="jumpOrder" /><el-button type="primary" @click="jumpOrder">打开订单</el-button></div>
    </el-dialog>
  </div>
</template>
