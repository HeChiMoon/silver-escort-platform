<script setup lang="ts">
import { watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bell, Checked, Collection, DataAnalysis, Document, FirstAidKit, List, Refresh, SwitchButton } from '@element-plus/icons-vue'
import { useSessionStore } from '../stores/session'
import { usePatrolStore } from '../stores/patrol'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()
const patrol = usePatrolStore()

const navigation = [
  { name: 'dashboard', label: '运营看板', icon: DataAnalysis },
  { name: 'escorts', label: '陪诊员审核', icon: Checked },
  { name: 'orders', label: '全局订单与仲裁', icon: List },
  { name: 'custody', label: '物件存证验链', icon: Collection },
  { name: 'alerts', label: '超时告警中心', icon: Bell },
  { name: 'audit-logs', label: '操作审计日志', icon: Document },
]

watch(() => session.token, (token) => {
  if (token) return
  patrol.reset()
  void router.replace({ name: 'login' })
})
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
      <div class="sidebar-footer"><span class="status-dot" />银发陪诊 · 杭州</div>
    </aside>
    <div class="workspace">
      <header class="topbar">
        <div class="breadcrumb"><span>工作台</span><span aria-hidden="true">/</span><strong>{{ route.meta.title }}</strong></div>
        <div class="actions">
          <el-tag effect="plain" type="success" round>非临床服务</el-tag>
          <el-button :icon="Refresh" :loading="patrol.running" @click="patrol.run">快速巡检</el-button>
          <span class="account-name">{{ session.user?.displayName || session.user?.username }}</span>
          <el-button :icon="SwitchButton" text @click="session.clear">退出</el-button>
        </div>
      </header>
      <main class="workspace-content">
        <div class="compliance"><el-icon><Checked /></el-icon>非临床陪诊履约追踪与医疗物件存证平台，不提供医疗诊断或代挂号</div>
        <RouterView />
      </main>
    </div>
  </div>
</template>
