<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import Screen from '../../components/Screen.vue'
import RoleNav from '../../components/RoleNav.vue'
import OrderList from '../../components/OrderList.vue'
import { sessionFor } from '../../stores/session'

const revision = ref(0)
onShow(() => { if (sessionFor('ESCORT')) revision.value++ })
</script>

<template>
  <Screen title="我的任务" eyebrow="陪诊员端 · 履约" hint="查看已承接的任务，进入详情打卡并登记物件。">
    <RoleNav role="ESCORT" active="tasks" />
    <OrderList :revision="revision" />
  </Screen>
</template>
