<script setup lang="ts">
import type { CustodyItem } from '../types/custody'
import { dateTime } from '../utils/format'
import { custodyStatuses, custodyTypes, enumLabel, statusTone } from '../utils/labels'
import EvidencePhoto from './EvidencePhoto.vue'

defineProps<{ items: CustodyItem[] }>()
</script>

<template>
  <el-table :data="items" row-key="id" empty-text="暂无托管物件">
    <el-table-column label="物件" min-width="145"><template #default="{ row }"><strong>{{ row.itemName }}</strong><small class="cell-secondary">{{ enumLabel(custodyTypes, row.itemType) }} · #{{ row.id }}</small><small v-if="row.description" class="cell-secondary">{{ row.description }}</small></template></el-table-column>
    <el-table-column label="状态" min-width="100"><template #default="{ row }"><el-tag :type="statusTone(row.status)">{{ enumLabel(custodyStatuses, row.status) }}</el-tag></template></el-table-column>
    <el-table-column label="交接凭证" min-width="168"><template #default="{ row }"><EvidencePhoto :path="row.handoverPhotoUrl" label="交接凭证照片" /><small class="cell-secondary">{{ dateTime(row.handoverConfirmedAt) }}</small></template></el-table-column>
    <el-table-column label="归还凭证" min-width="168"><template #default="{ row }"><EvidencePhoto :path="row.returnPhotoUrl" label="归还凭证照片" /><small class="cell-secondary">{{ dateTime(row.returnConfirmedAt) }}</small></template></el-table-column>
  </el-table>
</template>
