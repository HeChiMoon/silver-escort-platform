import { createApp } from 'vue'
import { createPinia } from 'pinia'
import {
  ElAlert, ElButton, ElCheckbox, ElConfigProvider, ElDialog, ElDrawer, ElEmpty, ElForm, ElFormItem,
  ElIcon, ElImage, ElInput, ElLoading, ElOption, ElPagination, ElSelect, ElTable, ElTableColumn,
  ElTabPane, ElTabs, ElTag, ElTimeline, ElTimelineItem,
} from 'element-plus'
import 'element-plus/dist/index.css'
import './style.css'
import App from './App.vue'
import { router } from './router'

const app = createApp(App)
app.use(createPinia())
app.use(router)
app.use(ElLoading)
for (const component of [
  ElAlert, ElButton, ElCheckbox, ElConfigProvider, ElDialog, ElDrawer, ElEmpty, ElForm, ElFormItem,
  ElIcon, ElImage, ElInput, ElOption, ElPagination, ElSelect, ElTable, ElTableColumn,
  ElTabPane, ElTabs, ElTag, ElTimeline, ElTimelineItem,
]) app.component(component.name!, component)

app.mount('#app')
