import axios, { type InternalAxiosRequestConfig } from 'axios';
import { ElMessage } from 'element-plus';
import { userAiConfig, openAiConfigModal } from './aiConfig';

interface RetryableConfig extends InternalAxiosRequestConfig {
  _retried?: boolean;
}

const baseURL = import.meta.env.VITE_API_BASE_URL || '';

const request = axios.create({
  baseURL,
  timeout: 120000
});

let refreshingPromise: Promise<string | null> | null = null;

async function tryRefreshAccessToken(): Promise<string | null> {
  const rt = sessionStorage.getItem('refreshToken');
  if (!rt) return null;
  if (!refreshingPromise) {
    refreshingPromise = axios
      .post(`${baseURL}/api/auth/refresh`, { refreshToken: rt }, { timeout: 15000 })
      .then((resp) => {
        if (resp.data?.code === 200 && resp.data?.data?.accessToken) {
          const { accessToken, refreshToken } = resp.data.data;
          sessionStorage.setItem('accessToken', accessToken);
          if (refreshToken) sessionStorage.setItem('refreshToken', refreshToken);
          return accessToken as string;
        }
        return null;
      })
      .catch(() => null)
      .finally(() => {
        refreshingPromise = null;
      });
  }
  return refreshingPromise;
}

function clearSessionAndRedirect() {
  sessionStorage.removeItem('accessToken');
  sessionStorage.removeItem('refreshToken');
  sessionStorage.removeItem('userRole');
  sessionStorage.removeItem('userEmail');
  if (window.location.pathname !== '/login') {
    window.location.href = '/login';
  }
}

request.interceptors.request.use((config) => {
  const token = sessionStorage.getItem('accessToken');
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  // 模式 A：浏览器本地存储 API Key，随请求头透传，服务端零落盘
  if (userAiConfig.apiKey && userAiConfig.apiKey.trim()) {
    config.headers['X-Ai-Api-Key'] = userAiConfig.apiKey.trim();
    if (userAiConfig.apiUrl && userAiConfig.apiUrl.trim()) {
      config.headers['X-Ai-Base-Url'] = userAiConfig.apiUrl.trim();
    }
    if (userAiConfig.model && userAiConfig.model.trim()) {
      config.headers['X-Ai-Model'] = userAiConfig.model.trim();
    }
  }
  return config;
});

request.interceptors.response.use(
  async (response) => {
    const res = response.data;
    if (res.code !== 200) {
      const rawMsg: string = res.msg || 'Error';
      const origConfig = response.config as RetryableConfig;
      const isAuthEndpoint = origConfig.url?.includes('/api/auth/');

      // 若访问令牌过期且存在 refreshToken，先静默续期并无感重放原请求
      if (
        !isAuthEndpoint &&
        !origConfig._retried &&
        rawMsg.includes('身份凭证无效或已过期') &&
        sessionStorage.getItem('refreshToken')
      ) {
        const newToken = await tryRefreshAccessToken();
        if (newToken) {
          origConfig._retried = true;
          origConfig.headers.Authorization = `Bearer ${newToken}`;
          return request(origConfig);
        }
      }

      if (rawMsg.includes('[NEED_API_KEY]')) {
        const cleanMsg = rawMsg.replace('[NEED_API_KEY]', '').trim();
        ElMessage.warning({
          message: cleanMsg,
          duration: 5000
        });
        openAiConfigModal();
        return Promise.reject(new Error(cleanMsg));
      }

      ElMessage.error(rawMsg);
      if (
        rawMsg.includes('请先登录') ||
        rawMsg.includes('请重新登录') ||
        rawMsg.includes('已被系统管理员封禁')
      ) {
        clearSessionAndRedirect();
      }
      return Promise.reject(new Error(rawMsg));
    }
    return res.data;
  },
  (error) => {
    ElMessage.error(error.message);
    return Promise.reject(error);
  }
);

export default request;
