<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { authApi } from '../../api/services'
import type { MobileRole } from '../../api/models'
import { apiOrigin, isWeixin, saveOrigin } from '../../api/http'
import { home, pinia, useSession } from '../../stores/session'
import { errorText } from '../../utils/envelope'
import Screen from '../../components/Screen.vue'

const session = useSession(pinia)
const registering = ref(false)
const username = ref('')
const password = ref('')
const displayName = ref('')
const phone = ref('')
const role = ref<MobileRole>('FAMILY')
const showOrigin = ref(isWeixin() && !apiOrigin())
const origin = ref(apiOrigin())
const error = ref('')
const busy = ref(false)
const demoEnabled = import.meta.env.DEV || import.meta.env.VITE_ENABLE_DEMO === 'true'
const demos = [{ username: 'family_hangzhou', label: '杭州家属' }, { username: 'escort_zhang', label: '已认证陪诊员' }, { username: 'escort_pending', label: '待审陪诊员' }]

onShow(() => {
  if (isWeixin() && !apiOrigin()) {
    showOrigin.value = true
    origin.value = apiOrigin()
  }
  session.restore()
  const current = session.user?.role
  if (session.token && (current === 'FAMILY' || current === 'ESCORT')) uni.reLaunch({ url: home(current) })
})

function fill(value: string) {
  registering.value = false
  username.value = value
  password.value = 'Silver@2026'
  error.value = ''
}

function wxCode() {
  if (!isWeixin()) return Promise.resolve(`silver-h5-demo-${role.value.toLowerCase()}`)
  return new Promise<string>((resolve, reject) => uni.login({
    provider: 'weixin',
    success: result => result.code ? resolve(result.code) : reject(new Error('未取得微信登录凭证')),
    fail: () => reject(new Error('微信登录未成功，请重试')),
  }))
}

async function submit(wechat = false) {
  if (busy.value) return
  error.value = ''
  busy.value = true
  try {
    if (showOrigin.value) saveOrigin(origin.value)
    const credentials = { username: username.value.trim(), password: password.value }
    if (!wechat && (!credentials.username || !credentials.password)) throw new Error('请输入用户名和密码')
    if (!wechat && registering.value && !displayName.value.trim()) throw new Error('请输入显示名称')
    const account = wechat
      ? await authApi.wechat({ code: await wxCode(), displayName: displayName.value.trim() || (role.value === 'FAMILY' ? '微信家属' : '微信陪诊员'), role: role.value })
      : registering.value
        ? await authApi.register({ ...credentials, displayName: displayName.value.trim(), phone: phone.value.trim(), role: role.value })
        : await authApi.login(credentials)
    session.signIn(account)
    password.value = ''
  } catch (cause) { error.value = errorText(cause) } finally { busy.value = false }
}
</script>

<template>
  <Screen title="银发陪诊" eyebrow="透明陪诊 · 杭州服务" hint="就诊进度清晰可见，重要物件交还全程留痕。">
    <view class="login-trust row"><text>✓ 实名与资质审核</text><text>✓ 费用透明可追溯</text><text>✓ 物件 SHA-256 存证</text></view>
    <view class="panel stack login-card">
      <view class="grid segmented"><button :class="['act', { soft: registering }]" @click="registering = false; error = ''">账号登录</button><button :class="['act', { soft: !registering }]" @click="registering = true; error = ''">注册账号</button></view>
      <label class="field">用户名<input v-model="username" class="input" maxlength="64" placeholder="请输入用户名" /></label>
      <label class="field">密码<input v-model="password" class="input" password maxlength="64" placeholder="请输入密码" /></label>
      <view v-if="registering">
        <label class="field">显示名称<input v-model="displayName" class="input" maxlength="64" placeholder="请输入显示名称" /></label>
        <label class="field">手机号码（选填）<input v-model="phone" class="input" type="text" inputmode="tel" maxlength="32" placeholder="请输入手机号码" /></label>
        <view class="grid"><button :class="['act', { soft: role !== 'FAMILY' }]" @click="role = 'FAMILY'">家属角色</button><button :class="['act', { soft: role !== 'ESCORT' }]" @click="role = 'ESCORT'">陪诊员角色</button></view>
      </view>
      <button class="act wide" :disabled="busy" @click="submit()">{{ registering ? '注册并登录' : '登录' }}</button>
      <view v-if="error" class="notice warning">⚠️ {{ error }}</view>
    </view>
    <view class="panel stack wechat-card"><text class="subheading">微信一键登录</text><text class="hint">{{ isWeixin() ? '使用微信授权快速进入服务' : 'H5 环境使用演示登录流程' }}</text><button class="act wide" :disabled="busy" @click="role = 'FAMILY'; submit(true)">◉ 微信一键登录</button><view class="grid"><button class="act soft" :disabled="busy" @click="role = 'FAMILY'; submit(true)">家属入口</button><button class="act soft" :disabled="busy" @click="role = 'ESCORT'; submit(true)">陪诊员入口</button></view></view>
    <view class="panel stack"><template v-if="demoEnabled"><text class="subheading">杭州演示入口</text><view class="row demo-pills"><button v-for="demo in demos" :key="demo.username" class="pill-button" :disabled="busy" @click="fill(demo.username)">{{ demo.label }}</button></view></template><button class="act quiet" @click="showOrigin = !showOrigin">{{ showOrigin ? '收起 API 地址设置' : '高级：设置 API 地址' }}</button><label v-if="showOrigin" class="field">API 服务地址<input v-model="origin" class="input" placeholder="留空使用默认设置" /></label></view>
  </Screen>
</template>
