import { createRouter, createWebHistory } from 'vue-router'
import { useSessionStore } from './stores/session'

export const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/login', name: 'login', component: () => import('./views/LoginView.vue'), meta: { title: '管理员登录' } },
    {
      path: '/', component: () => import('./layouts/AdminLayout.vue'), meta: { requiresAdmin: true },
      children: [
        { path: '', redirect: { name: 'dashboard' } },
        { path: 'dashboard', name: 'dashboard', component: () => import('./views/DashboardView.vue'), meta: { title: '运营看板' } },
        { path: 'escorts', name: 'escorts', component: () => import('./views/EscortsView.vue'), meta: { title: '陪诊员审核' } },
        { path: 'orders', name: 'orders', component: () => import('./views/OrdersView.vue'), meta: { title: '全局订单与仲裁' } },
        { path: 'custody-verify', name: 'custody', component: () => import('./views/CustodyVerifyView.vue'), meta: { title: '物件存证验链' } },
        { path: 'alerts', name: 'alerts', component: () => import('./views/AlertsView.vue'), meta: { title: '超时告警中心' } },
        { path: 'audit-logs', name: 'audit-logs', component: () => import('./views/AuditLogsView.vue'), meta: { title: '操作审计日志' } },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: { name: 'dashboard' } },
  ],
})

router.beforeEach((to) => {
  const session = useSessionStore()
  if (to.meta.requiresAdmin && !session.isAuthenticated()) return { name: 'login' }
  if (to.name === 'login' && session.isAuthenticated()) return { name: 'dashboard' }
})

router.afterEach((to) => {
  document.title = `${to.meta.title ?? '运营管理台'} · 银发陪诊`
})
