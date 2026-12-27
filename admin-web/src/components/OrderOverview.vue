<script setup lang="ts">
import type { OrderDetail } from '../types/orders'
import { dateTime, money } from '../utils/format'
import { enumLabel, milestoneTypes, orderStatuses, statusTone } from '../utils/labels'
import EvidencePhoto from './EvidencePhoto.vue'

defineProps<{ order: OrderDetail }>()
</script>

<template>
  <div class="order-summary">
    <div><small>订单 #{{ order.orderId }}</small><h2>{{ order.orderNo }}</h2></div>
    <el-tag :type="statusTone(order.status)">{{ enumLabel(orderStatuses, order.status) }}</el-tag>
  </div>
  <dl class="order-facts">
    <div><dt>医院与科室</dt><dd>{{ [order.hospitalName, order.hospitalCampus, order.departmentName].filter(Boolean).join(' · ') }}</dd></div>
    <div><dt>预约时间</dt><dd>{{ dateTime(order.appointmentTime) }}</dd></div>
    <div><dt>套餐</dt><dd>{{ order.packageDisplayName }}</dd></div>
    <div><dt>订单金额</dt><dd>{{ money(order.totalAmount) }}（基础 {{ money(order.baseAmount) }} / 增项 {{ money(order.extraAmount) }}）</dd></div>
    <div><dt>服务对象</dt><dd>{{ order.elderName || '—' }}{{ order.elderAge == null ? '' : ` · ${order.elderAge} 岁` }}{{ order.elderPhoneMasked ? ` · ${order.elderPhoneMasked}` : '' }}</dd></div>
    <div><dt>家属</dt><dd>{{ order.familyDisplayName || `#${order.familyUserId}` }}</dd></div>
    <div><dt>陪诊员</dt><dd>{{ order.escortDisplayName || (order.escortUserId ? `#${order.escortUserId}` : '未分配') }}{{ order.escortPhoneMasked ? ` · ${order.escortPhoneMasked}` : '' }}</dd></div>
    <div><dt>创建 / 更新</dt><dd>{{ dateTime(order.createdAt) }} / {{ dateTime(order.updatedAt) }}</dd></div>
    <div v-if="order.careTags || order.mobilityNote"><dt>照护需求</dt><dd>{{ [order.careTags, order.mobilityNote].filter(Boolean).join(' · ') }}</dd></div>
    <div v-if="order.serviceNote"><dt>服务备注</dt><dd>{{ order.serviceNote }}</dd></div>
    <div v-if="order.acceptedAt"><dt>接单时间</dt><dd>{{ dateTime(order.acceptedAt) }}</dd></div>
    <div v-if="order.arrivedAt"><dt>到院时间</dt><dd>{{ dateTime(order.arrivedAt) }}</dd></div>
    <div v-if="order.startedAt"><dt>服务开始</dt><dd>{{ dateTime(order.startedAt) }}</dd></div>
    <div v-if="order.completedAt"><dt>完成时间</dt><dd>{{ dateTime(order.completedAt) }}</dd></div>
    <div v-if="order.cancelledAt"><dt>取消时间</dt><dd>{{ dateTime(order.cancelledAt) }}</dd></div>
    <div v-if="order.cancelReason"><dt>取消原因</dt><dd>{{ order.cancelReason }}</dd></div>
    <div v-if="order.ratingScore != null"><dt>订单评价</dt><dd>{{ order.ratingScore }} 分 {{ order.ratingComment }}</dd></div>
    <div v-if="order.disputeReason"><dt>纠纷原因</dt><dd>{{ order.disputeReason }}</dd></div>
    <div v-if="order.disputeResolution"><dt>仲裁结果</dt><dd>{{ order.disputeResolution }}</dd></div>
  </dl>
  <section class="section-gap">
    <div class="panel-heading"><h2>履约节点</h2><el-tag effect="plain">{{ order.milestones.length }} 条</el-tag></div>
    <el-empty v-if="!order.milestones.length" description="暂无履约节点" :image-size="66" />
    <el-timeline v-else class="milestone-list">
      <el-timeline-item v-for="milestone in order.milestones" :key="milestone.id" :timestamp="dateTime(milestone.occurredAt)" placement="top" type="primary">
        <div class="milestone-card">
          <strong>{{ enumLabel(milestoneTypes, milestone.milestoneType) }}</strong>
          <p class="muted">{{ milestone.actorDisplayName || `操作者 #${milestone.actorUserId}` }}{{ milestone.remark ? ` · ${milestone.remark}` : '' }}</p>
          <EvidencePhoto v-if="milestone.photoUrl" :path="milestone.photoUrl" label="履约节点照片" />
          <div v-if="milestone.photoSha256" class="digest"><span>照片 SHA-256</span><code>{{ milestone.photoSha256 }}</code></div>
        </div>
      </el-timeline-item>
    </el-timeline>
  </section>
</template>
