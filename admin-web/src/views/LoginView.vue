<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Checked, FirstAidKit } from '@element-plus/icons-vue'
import { login } from '../api/admin'
import { errorText } from '../api/response'
import { useSessionStore } from '../stores/session'

const form = reactive({ username: '', password: '' })
const loading = ref(false)
const error = ref('')
const demoEnabled = import.meta.env.DEV || import.meta.env.VITE_ENABLE_DEMO === 'true'
const session = useSessionStore()
const router = useRouter()

function fillDemo() {
  if (!demoEnabled) return
  form.username = 'admin'
  form.password = 'Silver@2026'
  error.value = ''
}

async function submit() {
  if (loading.value) return
  const username = form.username.trim()
  if (!username || !form.password) {
    error.value = '请输入账号和密码'
    return
  }
  loading.value = true
  error.value = ''
  try {
    session.signIn(await login({ username, password: form.password }))
    await router.replace({ name: 'dashboard' })
  } catch (cause) {
    error.value = errorText(cause)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <main class="login-shell">
    <section class="login-intro">
      <div class="brand"><span class="brand-mark"><el-icon :size="22"><FirstAidKit /></el-icon></span><strong>银发陪诊</strong></div>
      <div class="login-hero">
        <p class="eyebrow">杭州 · 陪诊运营</p>
        <h1>透明履约<br>让陪诊更可信</h1>
        <p>以订单进度、陪诊员资质和医疗物件存证为核心，帮助运营团队在每一个关键节点留痕、核验与追责。</p>
        <div class="login-compliance"><el-icon><Checked /></el-icon>非临床陪诊履约追踪与医疗物件存证平台，不提供医疗诊断或代挂号</div>
        <div class="trust-grid">
          <div class="trust-pillar"><strong>全程留痕</strong><span>关键节点可追溯</span></div>
          <div class="trust-pillar"><strong>链式存证</strong><span>SHA-256 完整性校验</span></div>
          <div class="trust-pillar"><strong>合规运营</strong><span>敏感信息最小化展示</span></div>
        </div>
        <div class="hospital-pills"><span class="hospital-pill">浙大一院</span><span class="hospital-pill">浙大二院</span><span class="hospital-pill">浙江省人民医院</span><span class="hospital-pill">杭州市第一人民医院</span></div>
      </div>
    </section>
    <section class="login-form-panel">
      <div class="login-card panel">
        <p class="eyebrow">管理员入口</p>
        <h2>登录运营管理台</h2>
        <p class="muted">使用平台管理员账号进入杭州陪诊履约工作台。</p>
        <el-form label-position="top" @submit.prevent="submit">
          <el-form-item label="账号" for="username" required><el-input id="username" v-model="form.username" autocomplete="username" placeholder="请输入管理员账号" size="large" /></el-form-item>
          <el-form-item label="密码" for="password" required><el-input id="password" v-model="form.password" type="password" autocomplete="current-password" show-password placeholder="请输入密码" size="large" /></el-form-item>
          <el-alert v-if="error" class="request-error" :title="error" type="error" show-icon :closable="false" />
          <el-button type="primary" native-type="submit" size="large" :loading="loading" class="full-width">登录</el-button>
          <el-button v-if="demoEnabled" plain size="large" :disabled="loading" class="demo-button full-width" @click="fillDemo">填入杭州演示账号</el-button>
        </el-form>
      </div>
    </section>
  </main>
</template>
