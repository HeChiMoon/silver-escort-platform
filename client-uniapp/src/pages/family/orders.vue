<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import Screen from '../../components/Screen.vue'
import RoleNav from '../../components/RoleNav.vue'
import OrderList from '../../components/OrderList.vue'
import { sessionFor } from '../../stores/session'

const revision = ref(0)
onShow(() => { if (sessionFor('FAMILY')) revision.value++ })
</script>

<template>
  <Screen title="我的订单" eyebrow="家属端 · 订单" hint="查看预约、陪诊进度和物件交还记录。">
    <RoleNav role="FAMILY" active="orders" />
    <OrderList :revision="revision" />
  </Screen>
</template>
