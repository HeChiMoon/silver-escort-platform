<script setup lang="ts">
import { computed, watch } from 'vue'
import { Bell, Box, Checked, List, Refresh } from '@element-plus/icons-vue'
import { dashboardSummary } from '../api/admin'
import PageHeader from '../components/PageHeader.vue'
import { usePatrolStore } from '../stores/patrol'
import { dateTime } from '../utils/format'
import { orderStatuses } from '../utils/labels'
import { useRequest } from '../utils/use-request'

const patrol = usePatrolStore()
const { data: summary, loading, error, load } = useRequest(dashboardSummary)
watch(() => patrol.revision, () => void load(), { immediate: true })

const cards = computed(() => [
  { label: '待处理告警', value: summary.value?.openAlertsCount, icon: Bell, to: 'alerts', tone: 'rose' },
  { label: '待审核陪诊员', value: summary.value?.escortCountsByAuditStatus.PENDING ?? 0, icon: Checked, to: 'escorts', tone: 'amber' },
  { label: '在管未归还物件', value: summary.value?.unreturnedCustodyCount, icon: Box, to: 'custody', tone: 'amber' },
  { label: '累计订单', value: summary.value?.totalOrders, icon: List, to: 'orders', tone: 'jade' },
])
const hospitals = computed(() => [...(summary.value?.hospitalOrderCounts ?? [])].sort((first, second) => second.orderCount - first.orderCount))
const barMax = computed(() => Math.max(1, ...hospitals.value.map((hospital) => hospital.orderCount)))
</script>

<template>
  <PageHeader eyebrow="平台运营 / 总览" title="运营总览" description="把最需要行动的异常放在左上角，再逐层查看医院分布、订单状态和巡检结果。">
    <template #actions><el-button :loading="loading" @click="load">刷新数据</el-button><el-button type="primary" :icon="Refresh" :loading="patrol.running" @click="patrol.run">立即巡检</el-button></template>
  </PageHeader>
  <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
  <section v-loading="loading" class="metric-grid" aria-label="运营关键指标">
    <RouterLink v-for="card in cards" :key="card.label" :to="{ name: card.to }" class="panel metric-card">
      <div class="metric-label"><span class="metric-icon" :data-tone="card.tone"><el-icon :size="19"><component :is="card.icon" /></el-icon></span>{{ card.label }}</div>
      <strong>{{ card.value == null ? '—' : card.value.toLocaleString('zh-CN') }}</strong>
    </RouterLink>
  </section>
  <div class="dashboard-grid">
    <section class="panel padded-panel">
      <div class="panel-heading"><div><h2>杭州三甲医院订单排行</h2><p class="muted">按医院汇总当前订单量，优先关注高负载机构。</p></div><el-tag effect="plain">订单数</el-tag></div>
      <div v-if="hospitals.length" class="hospital-chart">
        <div v-for="(hospital, index) in hospitals" :key="hospital.hospitalName" class="hospital-bar"><div><span><strong>{{ index + 1 }}</strong>　{{ hospital.hospitalName }}</span><strong>{{ hospital.orderCount }} 单</strong></div><div class="bar-track" aria-hidden="true"><span :style="{ width: `${hospital.orderCount / barMax * 100}%` }" /></div></div>
      </div>
      <el-empty v-else :description="loading ? '正在加载' : '暂无医院订单数据'" :image-size="74" />
    </section>
    <section class="panel padded-panel">
      <div class="panel-heading"><div><h2>订单状态分布</h2><p class="muted">各履约阶段的订单数量。</p></div></div>
      <div v-for="(label, status) in orderStatuses" :key="status" class="distribution-row"><span class="status-line"><span class="status-dot" :class="`status-${status.toLowerCase()}`" />{{ label }}</span><strong class="tabular-nums">{{ summary ? summary.orderCountsByStatus[status] ?? 0 : '—' }}</strong></div>
    </section>
  </div>
  <section v-if="patrol.latest" class="panel padded-panel section-gap"><h2>最近一次巡检</h2><p>执行时间：{{ dateTime(patrol.latest.executedAt) }} · 新增 {{ patrol.latest.totalCreated }} 条告警</p><p class="muted">到院超时 {{ patrol.latest.lateArrivalCreated }} 条 · 履约停滞 {{ patrol.latest.milestoneStagnantCreated }} 条 · 物件未归还 {{ patrol.latest.unreturnedCustodyCreated }} 条</p></section>
</template>
