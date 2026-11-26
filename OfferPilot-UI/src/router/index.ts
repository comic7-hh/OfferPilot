import { createRouter, createWebHistory } from 'vue-router';
import { ElMessage } from 'element-plus';
import Layout from '../layout/Index.vue';

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      redirect: '/login'
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/Login.vue'),
      meta: { title: '登录 / 注册' }
    },
    {
      path: '/',
      component: Layout,
      children: [
        { path: 'reports', name: 'reports', component: () => import('../views/reports/Index.vue'), meta: { title: '面试报告' } },
        { path: 'plan', name: 'plan', component: () => import('../views/plan/Index.vue'), meta: { title: '学习计划' } },
        {
          path: 'interview',
          name: 'interview',
          component: () => import('../views/interview/Index.vue'),
          meta: { title: '模拟面试' }
        },
        {
          path: 'dashboard',
          name: 'dashboard',
          component: () => import('../views/dashboard/Index.vue'),
          meta: { title: '求职工作台' }
        },
        {
          path: 'resume',
          name: 'resume',
          component: () => import('../views/resume/Index.vue'),
          meta: { title: '我的简历' }
        },
        {
          path: 'jobs',
          name: 'jobs',
          component: () => import('../views/jobs/Index.vue'),
          meta: { title: '目标岗位' }
        },
        {
          path: 'ai-strategy',
          name: 'ai-strategy',
          component: () => import('../views/user/AiStrategy.vue'),
          meta: { title: 'AI 策略与人设配置' }
        },
        {
          path: 'ai-usage',
          name: 'ai-usage',
          component: () => import('../views/user/AiUsage.vue'),
          meta: { title: 'AI 用量与成本监控' }
        },
        {
          path: 'admin/overview',
          name: 'admin-overview',
          component: () => import('../views/admin/Overview.vue'),
          meta: { requiresAdmin: true, title: '运营与 AI 监控' }
        },
        {
          path: 'admin/users',
          name: 'admin-users',
          component: () => import('../views/admin/Users.vue'),
          meta: { requiresAdmin: true, title: '用户权限管理' }
        },
        {
          path: 'admin/prompts',
          name: 'admin-prompts',
          component: () => import('../views/admin/Prompts.vue'),
          meta: { requiresAdmin: true, title: 'AI 策略配置中心' }
        },
        {
          path: 'admin/logs',
          name: 'admin-logs',
          component: () => import('../views/admin/Logs.vue'),
          meta: { requiresAdmin: true, title: '系统审计日志' }
        },
        {
          path: 'admin/ai-usage',
          name: 'admin-ai-usage',
          component: () => import('../views/admin/AiUsage.vue'),
          meta: { requiresAdmin: true, title: '全站 AI 用量监控' }
        }
      ]
    }
  ]
});

router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('accessToken');
  if (to.name !== 'login' && !token) {
    return next('/login');
  }
  if (to.meta.requiresAdmin) {
    const role = localStorage.getItem('userRole');
    if (role !== 'ADMIN') {
      ElMessage.error('权限不足，仅超级管理员可访问该页面');
      return next('/dashboard');
    }
  }
  next();
});

router.afterEach((to) => {
  const pageTitle = typeof to.meta?.title === 'string' ? to.meta.title : '';
  document.title = pageTitle ? `${pageTitle} · OfferPilot` : 'OfferPilot · 智能求职领航平台';
});

router.onError((error, to) => {
  const msg = String(error?.message || error || '');
  const isChunkError =
    msg.includes('Failed to fetch dynamically imported module') ||
    msg.includes('Importing a module script failed') ||
    msg.includes('Unable to preload CSS') ||
    msg.includes('error loading dynamically imported module');
  if (isChunkError && to?.fullPath) {
    const key = 'offerpilot_chunk_reload_at';
    const last = Number(sessionStorage.getItem(key) || '0');
    if (Date.now() - last > 10000) {
      sessionStorage.setItem(key, String(Date.now()));
      window.location.assign(to.fullPath);
    }
  }
});

export default router;
