<script setup lang="ts">
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue';
import { useRouter, useRoute } from 'vue-router';
import { Bell, ArrowDown, Key, Connection, Delete, Check } from '@element-plus/icons-vue';
import { ElMessage } from 'element-plus';
import BrandLogo from '../components/BrandLogo.vue';
import request from '../utils/request';
import {
  userAiConfig,
  aiConfigModalVisible,
  hasCustomApiKey,
  maskedApiKey,
  AI_PROVIDER_PRESETS,
  saveUserAiConfig,
  clearUserAiConfig,
  openAiConfigModal,
  type UserAiConfig
} from '../utils/aiConfig';

const router = useRouter();
const route = useRoute();

const activeMenu = ref(route.path);
watch(() => route.path, (newPath) => {
  activeMenu.value = newPath;
  fetchQuotaStatus();
});

const userRole = ref(localStorage.getItem('userRole') || 'USER');
const userEmail = ref(localStorage.getItem('userEmail') || '求职者');
const isAdmin = computed(() => userRole.value === 'ADMIN');

// 免费体验额度状态
const quotaStatus = ref({
  dailyFreeLimit: 1,
  todayUsedCalls: 0,
  remainingFreeCalls: 1
});

const fetchQuotaStatus = async () => {
  if (!localStorage.getItem('accessToken')) return;
  try {
    const res = await request.get<any, { dailyFreeLimit: number; todayUsedCalls: number; remainingFreeCalls: number }>('/api/ai/quota-status');
    if (res) {
      quotaStatus.value = res;
    }
  } catch {
    // ignore background status error
  }
};

// 弹窗表单状态
const formState = ref<UserAiConfig>({
  provider: userAiConfig.provider,
  apiKey: userAiConfig.apiKey,
  apiUrl: userAiConfig.apiUrl,
  model: userAiConfig.model
});

const testingKey = ref(false);
const testResult = ref<{
  success: boolean;
  message: string;
  latencyMs?: number;
  model?: string;
} | null>(null);

watch(aiConfigModalVisible, (visible) => {
  if (visible) {
    formState.value = {
      provider: userAiConfig.provider,
      apiKey: userAiConfig.apiKey,
      apiUrl: userAiConfig.apiUrl,
      model: userAiConfig.model
    };
    testResult.value = null;
    fetchQuotaStatus();
  }
});

const currentPreset = computed(() => {
  return AI_PROVIDER_PRESETS.find((p) => p.id === formState.value.provider) || AI_PROVIDER_PRESETS[0];
});

const handleProviderChange = (providerId: UserAiConfig['provider']) => {
  formState.value.provider = providerId;
  const preset = AI_PROVIDER_PRESETS.find((p) => p.id === providerId);
  if (preset && providerId !== 'custom') {
    formState.value.apiUrl = preset.apiUrl;
    formState.value.model = preset.model;
  }
  testResult.value = null;
};

const handleTestConnection = async () => {
  if (!formState.value.apiKey || !formState.value.apiKey.trim()) {
    ElMessage.warning('请先输入您的 API Key');
    return;
  }
  testingKey.value = true;
  testResult.value = null;
  try {
    const res = await request.post<any, {
      success: boolean;
      model: string;
      endpoint: string;
      latencyMs: number;
      reply: string;
    }>('/api/ai/test-key', {
      apiKey: formState.value.apiKey.trim(),
      apiUrl: formState.value.apiUrl.trim(),
      model: formState.value.model.trim()
    });
    testResult.value = {
      success: true,
      message: `连接成功！模型响应 "${res.reply}"`,
      latencyMs: res.latencyMs,
      model: res.model
    };
    ElMessage.success(`连通性测试通过 (${res.latencyMs}ms)`);
  } catch (err: any) {
    testResult.value = {
      success: false,
      message: err?.message || '连接测试失败，请检查 Key 或接口地址'
    };
  } finally {
    testingKey.value = false;
  }
};

const handleSaveConfig = () => {
  if (!formState.value.apiKey || !formState.value.apiKey.trim()) {
    ElMessage.warning('请输入有效的 API Key，或点击“清除本地密钥”切回免费体验模式');
    return;
  }
  saveUserAiConfig(formState.value);
  aiConfigModalVisible.value = false;
  ElMessage.success('专属 API Key 已保存在浏览器本地并生效！');
};

const handleClearConfig = () => {
  clearUserAiConfig();
  formState.value = {
    provider: 'deepseek',
    apiKey: '',
    apiUrl: 'https://api.deepseek.com/chat/completions',
    model: 'deepseek-chat'
  };
  testResult.value = null;
  ElMessage.info('已清除本地专属 API Key，当前已切回平台免费体验模式');
};

const handleCrossTabAuthSync = (e: StorageEvent) => {
  if (!e.key || !['accessToken', 'userRole', 'userEmail'].includes(e.key)) return;
  const latestToken = localStorage.getItem('accessToken');
  if (!latestToken) {
    if (route.path !== '/login') {
      ElMessage.info('登录状态已在其他标签页退出');
      router.replace('/login');
    }
    return;
  }
  const nextRole = localStorage.getItem('userRole') || 'USER';
  const nextEmail = localStorage.getItem('userEmail') || '求职者';
  const roleChanged = nextRole !== userRole.value;
  const emailChanged = nextEmail !== userEmail.value;
  userRole.value = nextRole;
  userEmail.value = nextEmail;
  if (roleChanged || emailChanged) {
    fetchQuotaStatus();
    if (route.path.startsWith('/admin') && nextRole !== 'ADMIN') {
      ElMessage.warning(`其他标签页已切换为求职者账号（${nextEmail}），已同步返回工作台`);
      router.replace('/dashboard');
    } else if (!route.path.startsWith('/admin') && nextRole === 'ADMIN') {
      ElMessage.info(`其他标签页已登录管理员账号（${nextEmail}），已同步进入管理后台`);
      router.replace('/admin/overview');
    }
  }
};

onMounted(() => {
  fetchQuotaStatus();
  window.addEventListener('storage', handleCrossTabAuthSync);
});

onBeforeUnmount(() => {
  window.removeEventListener('storage', handleCrossTabAuthSync);
});

const handleSelect = (key: string) => {
  router.push(key);
};

const handleLogout = () => {
  localStorage.removeItem('accessToken');
  localStorage.removeItem('refreshToken');
  localStorage.removeItem('userRole');
  localStorage.removeItem('userEmail');
  router.push('/login');
};
</script>

<template>
  <el-container class="layout-container">
    <!-- 顶部导航 Header -->
    <el-header class="layout-header">
      <div class="header-left">
        <BrandLogo class="logo" size="md" clickable @click="router.push(isAdmin ? '/admin/overview' : '/dashboard')" />
        <el-menu 
          :default-active="activeMenu" 
          mode="horizontal" 
          class="top-menu" 
          :ellipsis="false" 
          @select="handleSelect"
        >
          <!-- 管理员顶部菜单 -->
          <template v-if="isAdmin">
            <el-menu-item index="/admin/overview">系统监控</el-menu-item>
            <el-menu-item index="/admin/users">用户管理</el-menu-item>
            <el-menu-item index="/admin/prompts">AI 策略配置</el-menu-item>
            <el-menu-item index="/admin/ai-usage">用量与成本</el-menu-item>
            <el-menu-item index="/admin/logs">审计日志</el-menu-item>
          </template>
          <!-- 求职者顶部菜单 -->
          <template v-else>
            <el-menu-item index="/dashboard">工作台</el-menu-item>
            <el-menu-item index="/resume">简历中心</el-menu-item>
            <el-menu-item index="/jobs">岗位中心</el-menu-item>
            <el-menu-item index="/interview">模拟面试</el-menu-item>
          </template>
        </el-menu>
      </div>
      
      <div class="header-right">
        <!-- BYOK API 密钥状态胶囊按钮 -->
        <div
          class="api-key-pill"
          :class="hasCustomApiKey ? 'pill-custom-active' : (quotaStatus.remainingFreeCalls > 0 ? 'pill-free-trial' : 'pill-exhausted')"
          @click="openAiConfigModal"
        >
          <el-icon :size="15"><Key /></el-icon>
          <span v-if="hasCustomApiKey">
            专属 Key 已启用 ({{ maskedApiKey }})
          </span>
          <span v-else-if="quotaStatus.remainingFreeCalls > 0">
            免费体验剩余 {{ quotaStatus.remainingFreeCalls }}/{{ quotaStatus.dailyFreeLimit }} 次 · 导入 API Key
          </span>
          <span v-else>
            免费体验已用完 · 点击导入 API Key
          </span>
        </div>

        <div class="notification">
          <el-badge is-dot class="item">
            <el-icon :size="20"><Bell /></el-icon>
          </el-badge>
        </div>
        <el-dropdown trigger="click">
          <span class="user-dropdown">
            <el-avatar 
              :size="32" 
              :src="isAdmin ? 'https://cube.elemecdn.com/0/88/03b0d39583f48206768a7534e55bcpng.png' : 'https://cube.elemecdn.com/3/7c/3ea6beec64369c2642b92c6726f1epng.png'" 
            />
            <span class="username">{{ userEmail }}</span>
            <el-tag v-if="isAdmin" size="small" type="warning" effect="dark" round class="role-badge">超级管理员</el-tag>
            <el-tag v-else size="small" type="info" effect="plain" round class="role-badge">求职者</el-tag>
            <el-icon><ArrowDown /></el-icon>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item @click="openAiConfigModal">🔑 API 密钥设置 (BYOK)</el-dropdown-item>
              <template v-if="isAdmin">
                <el-dropdown-item divided @click="router.push('/admin/overview')">运营监控后台</el-dropdown-item>
                <el-dropdown-item @click="router.push('/admin/users')">用户权限治理</el-dropdown-item>
                <el-dropdown-item @click="router.push('/admin/prompts')">AI 策略配置</el-dropdown-item>
                <el-dropdown-item @click="router.push('/admin/ai-usage')">AI 用量与成本</el-dropdown-item>
                <el-dropdown-item @click="router.push('/admin/logs')">系统审计日志</el-dropdown-item>
              </template>
              <el-dropdown-item divided @click="handleLogout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </el-header>

    <el-container class="main-body">
      <!-- 左侧边栏 Aside -->
      <el-aside width="230px" class="layout-aside">
        <el-menu
          :default-active="activeMenu"
          class="side-menu"
          @select="handleSelect"
        >
          <!-- 管理员纯净侧边栏：仅展示系统管理专区 -->
          <template v-if="isAdmin">
            <div class="menu-divider">
              <span class="divider-text">SYSTEM · 系统治理</span>
            </div>
            <el-menu-item index="/admin/users">
              <template #title>
                <span class="menu-icon tile-blue">👥</span>
                <span class="menu-text">用户权限管理</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/admin/logs">
              <template #title>
                <span class="menu-icon tile-orange">📜</span>
                <span class="menu-text">全局系统审计日志</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/admin/overview">
              <template #title>
                <span class="menu-icon tile-green">📈</span>
                <span class="menu-text">运营与 AI 监控</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/admin/prompts">
              <template #title>
                <span class="menu-icon tile-indigo">✨</span>
                <span class="menu-text">AI 策略与人设配置</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/admin/ai-usage">
              <template #title>
                <span class="menu-icon tile-teal">📊</span>
                <span class="menu-text">AI 用量与成本监控</span>
              </template>
            </el-menu-item>
          </template>

          <!-- 普通求职者侧边栏：仿 iOS 设置彩色圆角图标底座 -->
          <template v-else>
            <div class="menu-divider">
              <span class="divider-text">WORKSPACE · 求职领航</span>
            </div>
            <el-menu-item index="/dashboard">
              <template #title>
                <span class="menu-icon tile-blue">📊</span>
                <span class="menu-text">概览</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/resume">
              <template #title>
                <span class="menu-icon tile-indigo">📄</span>
                <span class="menu-text">我的简历</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/jobs">
              <template #title>
                <span class="menu-icon tile-orange">🎯</span>
                <span class="menu-text">目标岗位</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/interview">
              <template #title>
                <span class="menu-icon tile-green">💬</span>
                <span class="menu-text">模拟面试</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/reports">
              <template #title>
                <span class="menu-icon tile-purple">📈</span>
                <span class="menu-text">面试报告</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/plan">
              <template #title>
                <span class="menu-icon tile-pink">🗓️</span>
                <span class="menu-text">学习计划</span>
              </template>
            </el-menu-item>
            <div class="menu-divider" style="margin-top: 14px;">
              <span class="divider-text">PREFERENCES · 偏好</span>
            </div>
            <el-menu-item index="/ai-strategy">
              <template #title>
                <span class="menu-icon tile-teal">✨</span>
                <span class="menu-text">AI 策略与人设配置</span>
              </template>
            </el-menu-item>
            <el-menu-item index="/ai-usage">
              <template #title>
                <span class="menu-icon tile-gray">⚡</span>
                <span class="menu-text">AI 用量与成本监控</span>
              </template>
            </el-menu-item>
          </template>
        </el-menu>
      </el-aside>

      <!-- 主内容区 Main -->
      <el-main class="layout-main" :class="{ 'compact-main': route.path === '/interview' }">
        <router-view v-slot="{ Component }">
          <transition name="fade-transform" mode="out-in">
            <component :is="Component" />
          </transition>
        </router-view>
      </el-main>
    </el-container>

    <!-- BYOK 专属 API Key 配置弹窗 -->
    <el-dialog
      v-model="aiConfigModalVisible"
      title="🔑 AI 模型与专属 API Key 设置 (BYOK)"
      width="560px"
      align-center
      class="byok-dialog"
    >
      <div class="byok-body">
        <!-- 零落盘隐私承诺横幅 -->
        <div class="privacy-banner">
          <div class="privacy-title">🛡️ 零落盘隐私安全承诺（模式 A）</div>
          <div class="privacy-desc">
            您的 API Key <strong>仅保存在当前浏览器的本地存储 (LocalStorage)</strong> 中，每次请求通过加密请求头实时透传、用完即焚，服务端数据库与日志<strong>绝不存储</strong>您的密钥。
          </div>
        </div>

        <!-- 当前额度与通道状态 -->
        <div class="mode-status-bar" :class="hasCustomApiKey ? 'status-custom' : 'status-trial'">
          <div class="status-left">
            <span class="status-dot"></span>
            <span v-if="hasCustomApiKey">
              当前通道：<strong>专属 API Key 直连模式</strong>（已绑定 {{ maskedApiKey }}，不限调用次数）
            </span>
            <span v-else>
              当前通道：<strong>平台公共免费体验模式</strong>（今日剩余免费次数：<strong>{{ quotaStatus.remainingFreeCalls }} / {{ quotaStatus.dailyFreeLimit }}</strong> 次）
            </span>
          </div>
        </div>

        <!-- 厂商预设选择 -->
        <div class="form-section">
          <div class="section-label">
            <span>1. 选择大模型服务商（兼容 OpenAI 接口标准）</span>
            <a
              v-if="currentPreset?.portalUrl"
              :href="currentPreset.portalUrl"
              target="_blank"
              rel="noopener noreferrer"
              class="portal-link"
            >
              {{ currentPreset.portalLabel }}
            </a>
          </div>
          <div class="provider-grid">
            <div
              v-for="item in AI_PROVIDER_PRESETS"
              :key="item.id"
              class="provider-chip"
              :class="{ active: formState.provider === item.id }"
              @click="handleProviderChange(item.id)"
            >
              {{ item.label }}
            </div>
          </div>
        </div>

        <!-- 密钥与端点配置表单 -->
        <el-form label-position="top" class="byok-form">
          <el-form-item label="2. 您的专属 API Key">
            <el-input
              v-model="formState.apiKey"
              type="password"
              show-password
              clearable
              :placeholder="currentPreset?.keyPlaceholder || 'sk-...'"
            />
          </el-form-item>

          <div class="form-row-2">
            <el-form-item label="3. 接口地址 (Base URL)">
              <el-input
                v-model="formState.apiUrl"
                placeholder="https://api.deepseek.com/chat/completions"
              />
            </el-form-item>
            <el-form-item label="4. 模型名称 (Model)">
              <el-input
                v-model="formState.model"
                placeholder="deepseek-chat"
              />
            </el-form-item>
          </div>
        </el-form>

        <!-- 连通性测试反馈区 -->
        <div
          v-if="testResult"
          class="test-result-box"
          :class="testResult.success ? 'test-ok' : 'test-fail'"
        >
          <span v-if="testResult.success">
            ✅ {{ testResult.message }} · 模型: <code>{{ testResult.model }}</code> · 延迟: <strong>{{ testResult.latencyMs }}ms</strong>
          </span>
          <span v-else>
            ❌ {{ testResult.message }}
          </span>
        </div>
      </div>

      <template #footer>
        <div class="byok-footer">
          <div class="footer-left">
            <el-button
              round
              :icon="Connection"
              :loading="testingKey"
              @click="handleTestConnection"
            >
              测试连通性
            </el-button>
            <el-button
              v-if="hasCustomApiKey"
              round
              type="danger"
              plain
              :icon="Delete"
              @click="handleClearConfig"
            >
              清除本地密钥
            </el-button>
          </div>
          <div class="footer-right">
            <el-button round @click="aiConfigModalVisible = false">取消</el-button>
            <el-button type="primary" round :icon="Check" @click="handleSaveConfig">
              保存并启用
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </el-container>
</template>

<style scoped>
.layout-container {
  height: 100vh;
  width: 100vw;
  background-color: var(--ios-bg-grouped);
  background-image:
    radial-gradient(circle at 10% 6%, rgba(0, 122, 255, 0.065) 0%, transparent 42%),
    radial-gradient(circle at 92% 94%, rgba(88, 86, 214, 0.055) 0%, transparent 45%);
  overflow: hidden;
}

/* Apple 毛玻璃半透明导航顶栏 */
.layout-header {
  height: 62px;
  background: rgba(255, 255, 255, 0.76);
  backdrop-filter: saturate(180%) blur(26px);
  -webkit-backdrop-filter: saturate(180%) blur(26px);
  border-bottom: 0.5px solid rgba(60, 60, 67, 0.11);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 28px;
  z-index: 20;
}

.header-left {
  display: flex;
  align-items: center;
}

.logo {
  margin-right: 28px;
  transition: transform 0.28s var(--ios-spring-bouncy);
}
.logo:active {
  transform: scale(0.95);
}

/* iOS 胶囊分段滑块式顶部菜单（彻底去除 Android 风格下划线） */
.top-menu {
  border-bottom: none !important;
  background: rgba(118, 118, 128, 0.1) !important;
  padding: 4px !important;
  border-radius: 999px !important;
  height: 40px !important;
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
:deep(.el-menu--horizontal > .el-menu-item) {
  height: 32px !important;
  line-height: 32px !important;
  padding: 0 16px !important;
  border-radius: 999px !important;
  font-size: 13.5px;
  font-weight: 550;
  color: rgba(60, 60, 67, 0.76) !important;
  border-bottom: none !important;
  background: transparent !important;
  transition:
    background-color 0.25s var(--ios-spring),
    color 0.2s ease,
    transform 0.22s var(--ios-spring-bouncy),
    box-shadow 0.25s var(--ios-spring) !important;
}
:deep(.el-menu--horizontal > .el-menu-item:hover) {
  color: #000000 !important;
  background: rgba(255, 255, 255, 0.45) !important;
}
:deep(.el-menu--horizontal > .el-menu-item:active) {
  transform: scale(0.94);
}
:deep(.el-menu--horizontal > .el-menu-item.is-active) {
  color: var(--ios-blue) !important;
  font-weight: 650 !important;
  background-color: #ffffff !important;
  border-bottom: none !important;
  box-shadow: 0 3px 8px rgba(0, 0, 0, 0.1), 0 1px 2px rgba(0, 0, 0, 0.04);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 14px;
}

/* API Key 顶部灵动胶囊按钮 */
.api-key-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 14px;
  border-radius: 9999px;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  transition: transform 0.3s var(--ios-spring-bouncy), background-color 0.2s ease, box-shadow 0.2s ease;
  user-select: none;
}
.api-key-pill:active {
  transform: scale(0.95);
}

.pill-custom-active {
  background: rgba(52, 199, 89, 0.14);
  color: #1d9a43;
  border: 0.5px solid rgba(52, 199, 89, 0.35);
}
.pill-custom-active:hover {
  background: rgba(52, 199, 89, 0.2);
}

.pill-free-trial {
  background: rgba(0, 122, 255, 0.11);
  color: var(--ios-blue);
  border: 0.5px solid rgba(0, 122, 255, 0.26);
}
.pill-free-trial:hover {
  background: rgba(0, 122, 255, 0.17);
}

.pill-exhausted {
  background: rgba(255, 149, 0, 0.14);
  color: #c96e00;
  border: 0.5px solid rgba(255, 149, 0, 0.35);
}
.pill-exhausted:hover {
  background: rgba(255, 149, 0, 0.22);
}

.notification {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: rgba(118, 118, 128, 0.09);
  cursor: pointer;
  color: rgba(60, 60, 67, 0.78);
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.28s var(--ios-spring-bouncy), background-color 0.2s ease, color 0.2s ease;
}
.notification:hover {
  background: rgba(0, 122, 255, 0.12);
  color: var(--ios-blue);
  animation: iosBellSwing 0.5s var(--ios-spring-bouncy);
}
.notification:active {
  transform: scale(0.9);
}

@keyframes iosBellSwing {
  0%, 100% { transform: rotate(0deg); }
  25% { transform: rotate(12deg); }
  55% { transform: rotate(-10deg); }
  80% { transform: rotate(5deg); }
}

.user-dropdown {
  display: flex;
  align-items: center;
  cursor: pointer;
  gap: 8px;
  padding: 4px 10px 4px 5px;
  border-radius: 999px;
  background: rgba(118, 118, 128, 0.08);
  transition: transform 0.28s var(--ios-spring-bouncy), background-color 0.2s ease;
}
.user-dropdown:hover {
  background: rgba(118, 118, 128, 0.14);
}
.user-dropdown:active {
  transform: scale(0.96);
}
.username {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ios-label-primary);
}

/* 主体容器 */
.main-body {
  height: calc(100vh - 62px);
  overflow: hidden;
}

/* iPadOS 18 悬浮半透明毛玻璃圆角侧边栏 */
.layout-aside {
  width: 236px !important;
  margin: 12px 0 12px 14px;
  padding: 12px 0;
  background: rgba(255, 255, 255, 0.78);
  backdrop-filter: saturate(180%) blur(26px);
  -webkit-backdrop-filter: saturate(180%) blur(26px);
  border: 0.5px solid rgba(255, 255, 255, 0.85);
  border-radius: 22px;
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.045), 0 1px 2px rgba(0, 0, 0, 0.03);
  overflow-y: auto;
}

.side-menu {
  border-right: none !important;
  background: transparent !important;
}
:deep(.side-menu .el-menu-item) {
  height: 44px;
  line-height: 44px;
  margin: 3px 10px;
  padding: 0 12px !important;
  border-radius: 13px;
  color: #2c2c2e;
  font-weight: 500;
  display: flex;
  align-items: center;
  transition:
    background-color 0.22s var(--ios-spring),
    color 0.2s ease,
    transform 0.26s var(--ios-spring-bouncy),
    box-shadow 0.22s var(--ios-spring);
}
:deep(.side-menu .el-menu-item:hover) {
  background-color: rgba(118, 118, 128, 0.09);
}
:deep(.side-menu .el-menu-item:active) {
  transform: scale(0.965);
}
:deep(.side-menu .el-menu-item.is-active) {
  background-color: rgba(0, 122, 255, 0.12);
  color: var(--ios-blue);
  font-weight: 650;
}

/* 仿 iOS「设置」App 圆角方形彩色图标块 (Squircle Icon Tile) */
.menu-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  min-width: 28px;
  height: 28px;
  border-radius: 8px;
  font-size: 14px;
  line-height: 1;
  text-align: center;
  flex-shrink: 0;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.08);
  transition: transform 0.28s var(--ios-spring-bouncy);
}
:deep(.side-menu .el-menu-item:hover) .menu-icon,
:deep(.side-menu .el-menu-item.is-active) .menu-icon {
  transform: scale(1.07);
}

.tile-blue   { background: linear-gradient(180deg, #3395ff 0%, #007aff 100%); }
.tile-green  { background: linear-gradient(180deg, #4cd964 0%, #34c759 100%); }
.tile-orange { background: linear-gradient(180deg, #ffb340 0%, #ff9500 100%); }
.tile-indigo { background: linear-gradient(180deg, #7472e8 0%, #5856d6 100%); }
.tile-purple { background: linear-gradient(180deg, #bf5af2 0%, #af52de 100%); }
.tile-pink   { background: linear-gradient(180deg, #ff6482 0%, #ff2d55 100%); }
.tile-teal   { background: linear-gradient(180deg, #5ac8fa 0%, #30b0c7 100%); }
.tile-gray   { background: linear-gradient(180deg, #aeaeb2 0%, #8e8e93 100%); }

.menu-text {
  margin-left: 11px;
  font-size: 13.8px;
  letter-spacing: -0.01em;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.menu-divider {
  margin: 8px 14px 6px;
  padding: 0 8px;
  display: flex;
  align-items: center;
}

.divider-text {
  font-size: 10.5px;
  font-weight: 700;
  color: rgba(60, 60, 67, 0.45);
  letter-spacing: 0.06em;
  text-transform: uppercase;
}

.role-badge {
  margin-left: 2px;
  font-weight: 600;
  font-size: 11px;
}

/* Main 样式 */
.layout-main {
  padding: 20px 26px;
  overflow-y: auto;
  box-sizing: border-box;
}
.layout-main.compact-main {
  padding: 12px 16px;
  overflow-y: hidden;
}
@media (max-width: 1024px) {
  .layout-main.compact-main {
    overflow-y: auto;
  }
}

/* BYOK 配置弹窗内部样式 */
.byok-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.privacy-banner {
  background: #f0fdf4;
  border: 1px solid #bbf7d0;
  border-radius: 12px;
  padding: 12px 14px;
}

.privacy-title {
  font-size: 13px;
  font-weight: 700;
  color: #15803d;
  margin-bottom: 4px;
}

.privacy-desc {
  font-size: 12px;
  color: #166534;
  line-height: 1.5;
}

.mode-status-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border-radius: 10px;
  font-size: 12.5px;
}

.status-custom {
  background: #eff6ff;
  color: #1d4ed8;
  border: 1px solid #bfdbfe;
}

.status-trial {
  background: #fffbeb;
  color: #b45309;
  border: 1px solid #fde68a;
}

.status-left {
  display: flex;
  align-items: center;
  gap: 8px;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: currentColor;
}

.form-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.section-label {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 13px;
  font-weight: 600;
  color: #334155;
}

.portal-link {
  font-size: 12px;
  font-weight: 600;
  color: #2563eb;
  text-decoration: none;
}
.portal-link:hover {
  text-decoration: underline;
}

.provider-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.provider-chip {
  padding: 6px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 500;
  background: #f1f5f9;
  color: #475569;
  border: 1px solid transparent;
  cursor: pointer;
  transition: all 0.15s;
}
.provider-chip:hover {
  background: #e2e8f0;
}
.provider-chip.active {
  background: #eff6ff;
  color: #2563eb;
  border-color: #93c5fd;
  font-weight: 600;
}

.byok-form :deep(.el-form-item) {
  margin-bottom: 12px;
}

.form-row-2 {
  display: grid;
  grid-template-columns: 1.5fr 1fr;
  gap: 12px;
}

.test-result-box {
  padding: 10px 14px;
  border-radius: 10px;
  font-size: 12.5px;
  line-height: 1.5;
}
.test-ok {
  background: #ecfdf5;
  color: #065f46;
  border: 1px solid #a7f3d0;
}
.test-fail {
  background: #fef2f2;
  color: #991b1b;
  border: 1px solid #fecaca;
}

.byok-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}
.footer-left,
.footer-right {
  display: flex;
  gap: 8px;
}

/* iOS App 层级阻尼弹簧页面切换动画 */
.fade-transform-enter-active {
  transition: opacity 0.36s var(--ios-spring), transform 0.38s var(--ios-spring);
}
.fade-transform-leave-active {
  transition: opacity 0.16s ease, transform 0.18s ease;
}
.fade-transform-enter-from {
  opacity: 0;
  transform: translateY(10px) scale(0.988);
}
.fade-transform-leave-to {
  opacity: 0;
  transform: translateY(-6px) scale(0.994);
}
@media (max-width: 800px) {
  .layout-header { padding: 0 12px; }
  .logo { margin-right: 12px; font-size: 18px; }
  .top-menu, .notification, .username { display: none; }
  .layout-aside { width: 64px !important; }
  .menu-text { display: none; }
  :deep(.side-menu .el-menu-item) { margin: 4px; padding: 0 !important; justify-content: center; }
  .layout-main { padding: 16px 12px; }
}
@media print {
  .layout-header, .layout-aside { display: none !important; }
  .layout-container, .main-body, .layout-main {
    height: auto !important;
    width: 100% !important;
    overflow: visible !important;
    padding: 0 !important;
    margin: 0 !important;
    background: #ffffff !important;
  }
}
</style>
