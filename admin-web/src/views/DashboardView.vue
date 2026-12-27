<script setup lang="ts">
import { computed, watch } from 'vue'
import { Bell, Box, Checked, DataAnalysis, List, Refresh } from '@element-plus/icons-vue'
import { dashboardSummary } from '../api/admin'
import PageHeader from '../components/PageHeader.vue'
import { usePatrolStore } from '../stores/patrol'
import { dateTime } from '../utils/format'
import { orderStatuses, statusTone } from '../utils/labels'
import { useRequest } from '../utils/use-request'

const patrol = usePatrolStore()
const { data: summary, loading, error, load } = useRequest(dashboardSummary)
watch(() => patrol.revision, () => void load(), { immediate: true })

const cards = computed(() => [
  { label: '累计订单', value: summary.value?.totalOrders, icon: List, to: 'orders', tone: 'jade' },
  { label: '陪诊员总数', value: summary.value?.totalEscorts, icon: DataAnalysis, to: 'escorts', tone: 'jade' },
  { label: '待审核资质', value: summary.value ? summary.value.escortCountsByAuditStatus.PENDING ?? 0 : null, icon: Checked, to: 'escorts', tone: 'amber' },
  { label: '待处理告警', value: summary.value?.openAlertsCount, icon: Bell, to: 'alerts', tone: 'rose' },
  { label: '未归还物件', value: summary.value?.unreturnedCustodyCount, icon: Box, to: 'custody', tone: 'amber' },
])

const hospitals = computed(() => [...(summary.value?.hospitalOrderCounts ?? [])].sort((first, second) => second.orderCount - first.orderCount))
const barMax = computed(() => Math.max(1, ...hospitals.value.map((hospital) => hospital.orderCount)))
</script>

<template>
  <PageHeader eyebrow="平台运营 / 总览" title="运营看板" description="查看陪诊订单、资质审核、异常告警和物件归还情况。">
    <template #actions>
      <el-button :loading="loading" @click="load">刷新数据</el-button>
      <el-button type="primary" :icon="Refresh" :loading="patrol.running" @click="patrol.run">立即巡检</el-button>
    </template>
  </PageHeader>
  <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
  <section v-loading="loading" class="metric-grid" aria-label="运营指标">
    <RouterLink v-for="card in cards" :key="card.label" :to="{ name: card.to }" class="panel metric-card">
      <div class="metric-label"><span class="metric-icon" :data-tone="card.tone"><el-icon :size="19"><component :is="card.icon" /></el-icon></span>{{ card.label }}</div>
      <strong>{{ card.value == null ? '—' : card.value.toLocaleString('zh-CN') }}</strong>
    </RouterLink>
  </section>
  <div class="dashboard-grid">
    <section class="panel padded-panel">
      <div class="panel-heading"><div><h2>医院订单对比</h2><p class="muted">杭州陪诊订单 · 按医院汇总</p></div><el-tag effect="plain">订单量</el-tag></div>
      <div v-if="hospitals.length" class="hospital-chart">
        <div v-for="hospital in hospitals" :key="hospital.hospitalName" class="hospital-bar">
          <div><span>{{ hospital.hospitalName }}</span><strong>{{ hospital.orderCount }} 单</strong></div>
          <div class="bar-track" aria-hidden="true"><span :style="{ width: `${hospital.orderCount / barMax * 100}%` }" /></div>
        </div>
      </div>
      <el-empty v-else :description="loading ? '正在加载' : '暂无医院订单数据'" :image-size="74" />
    </section>
    <section class="panel padded-panel">
      <div class="panel-heading"><div><h2>订单状态分布</h2><p class="muted">各履约阶段的订单数</p></div></div>
      <div v-for="(label, status) in orderStatuses" :key="status" class="distribution-row">
        <el-tag :type="statusTone(status)" effect="light">{{ label }}</el-tag>
        <strong>{{ summary ? summary.orderCountsByStatus[status] ?? 0 : '—' }}</strong>
      </div>
    </section>
  </div>
  <section v-if="patrol.latest" class="panel padded-panel patrol-report">
    <h2>最近一次巡检</h2>
    <p>执行时间：{{ dateTime(patrol.latest.executedAt) }} · 新增 {{ patrol.latest.totalCreated }} 条告警</p>
    <p class="muted">到院超时 {{ patrol.latest.lateArrivalCreated }} 条 · 履约停滞 {{ patrol.latest.milestoneStagnantCreated }} 条 · 物件未归还 {{ patrol.latest.unreturnedCustodyCreated }} 条</p>
  </section>
</template>
