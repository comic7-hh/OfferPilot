import { reactive, ref, computed } from 'vue';

export interface UserAiConfig {
  provider: 'deepseek' | 'siliconflow' | 'qwen' | 'kimi' | 'custom';
  apiKey: string;
  apiUrl: string;
  model: string;
}

export interface ProviderPreset {
  id: UserAiConfig['provider'];
  label: string;
  apiUrl: string;
  model: string;
  keyPlaceholder: string;
  portalUrl: string;
  portalLabel: string;
}

export const AI_PROVIDER_PRESETS: ProviderPreset[] = [
  {
    id: 'deepseek',
    label: 'DeepSeek 官方',
    apiUrl: 'https://api.deepseek.com/chat/completions',
    model: 'deepseek-chat',
    keyPlaceholder: 'sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx',
    portalUrl: 'https://platform.deepseek.com/api_keys',
    portalLabel: '前往 DeepSeek 开放平台获取 Key ↗'
  },
  {
    id: 'siliconflow',
    label: '硅基流动 SiliconFlow',
    apiUrl: 'https://api.siliconflow.cn/v1/chat/completions',
    model: 'deepseek-ai/DeepSeek-V3',
    keyPlaceholder: 'sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx',
    portalUrl: 'https://cloud.siliconflow.cn/account/ak',
    portalLabel: '前往硅基流动控制台获取 Key ↗'
  },
  {
    id: 'qwen',
    label: '阿里云百炼 (通义千问)',
    apiUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions',
    model: 'qwen-plus',
    keyPlaceholder: 'sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx',
    portalUrl: 'https://bailian.console.aliyun.com/?apiKey=1',
    portalLabel: '前往阿里云百炼获取 Key ↗'
  },
  {
    id: 'kimi',
    label: 'Moonshot (Kimi)',
    apiUrl: 'https://api.moonshot.cn/v1/chat/completions',
    model: 'moonshot-v1-8k',
    keyPlaceholder: 'sk-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx',
    portalUrl: 'https://platform.moonshot.cn/console/api-keys',
    portalLabel: '前往 Moonshot 开放平台获取 Key ↗'
  },
  {
    id: 'custom',
    label: '自定义 OpenAI 兼容',
    apiUrl: 'https://api.openai.com/v1/chat/completions',
    model: 'gpt-4o-mini',
    keyPlaceholder: 'sk-...',
    portalUrl: '',
    portalLabel: ''
  }
];

const STORAGE_KEY = 'offerpilot_byok_config_v1';
const LOCAL_ENC_PREFIX = 'OP_ENC_V1:';

/**
 * 浏览器本地密钥流加密混淆：防止 API Key 以明文 sk-... 形式裸露在 LocalStorage 面板中
 */
function deriveOriginSeed(): Uint8Array {
  const origin = typeof window !== 'undefined' ? window.location.origin : 'offerpilot-local';
  const seedStr = `OfferPilot::BYOK::${origin}::v1`;
  return new TextEncoder().encode(seedStr);
}

function encodeLocalKey(plainKey: string): string {
  const trimmed = (plainKey || '').trim();
  if (!trimmed) return '';
  const data = new TextEncoder().encode(trimmed);
  const seed = deriveOriginSeed();
  const salt = new Uint8Array(8);
  if (typeof crypto !== 'undefined' && crypto.getRandomValues) {
    crypto.getRandomValues(salt);
  } else {
    for (let i = 0; i < 8; i++) salt[i] = (i * 37 + 19) & 0xff;
  }
  const out = new Uint8Array(salt.length + data.length);
  out.set(salt, 0);
  for (let i = 0; i < data.length; i++) {
    const mask = seed[i % seed.length] ^ salt[i % salt.length] ^ ((i * 31) & 0xff);
    out[salt.length + i] = data[i] ^ mask;
  }
  let bin = '';
  out.forEach((b) => { bin += String.fromCharCode(b); });
  return LOCAL_ENC_PREFIX + btoa(bin);
}

function decodeLocalKey(stored: string): string {
  if (!stored) return '';
  if (!stored.startsWith(LOCAL_ENC_PREFIX)) {
    // 兼容历史版本已存明文，读取后自动升级加密
    return stored.trim();
  }
  try {
    const bin = atob(stored.slice(LOCAL_ENC_PREFIX.length));
    const bytes = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
    if (bytes.length <= 8) return '';
    const salt = bytes.slice(0, 8);
    const cipher = bytes.slice(8);
    const seed = deriveOriginSeed();
    const plain = new Uint8Array(cipher.length);
    for (let i = 0; i < cipher.length; i++) {
      const mask = seed[i % seed.length] ^ salt[i % salt.length] ^ ((i * 31) & 0xff);
      plain[i] = cipher[i] ^ mask;
    }
    return new TextDecoder().decode(plain).trim();
  } catch {
    return '';
  }
}

function persistEncrypted(cfg: UserAiConfig) {
  const storedPayload = {
    provider: cfg.provider,
    apiKey: encodeLocalKey(cfg.apiKey),
    apiUrl: cfg.apiUrl,
    model: cfg.model
  };
  localStorage.setItem(STORAGE_KEY, JSON.stringify(storedPayload));
}

function loadFromStorage(): UserAiConfig {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      const rawKey = typeof parsed.apiKey === 'string' ? parsed.apiKey : '';
      const decodedKey = decodeLocalKey(rawKey);
      const loaded: UserAiConfig = {
        provider: parsed.provider || 'deepseek',
        apiKey: decodedKey,
        apiUrl: parsed.apiUrl || 'https://api.deepseek.com/chat/completions',
        model: parsed.model || 'deepseek-chat'
      };
      // 若检测到旧版明文存储，自动静默升级为密文写回
      if (rawKey && !rawKey.startsWith(LOCAL_ENC_PREFIX)) {
        persistEncrypted(loaded);
      }
      return loaded;
    }
  } catch {
    // ignore parse errors
  }
  return {
    provider: 'deepseek',
    apiKey: '',
    apiUrl: 'https://api.deepseek.com/chat/completions',
    model: 'deepseek-chat'
  };
}

export const userAiConfig = reactive<UserAiConfig>(loadFromStorage());
export const aiConfigModalVisible = ref(false);

export const hasCustomApiKey = computed(() => {
  return Boolean(userAiConfig.apiKey && userAiConfig.apiKey.trim().length > 0);
});

export const maskedApiKey = computed(() => {
  const key = (userAiConfig.apiKey || '').trim();
  if (!key) return '';
  if (key.length <= 8) return '****';
  return `${key.slice(0, 4)}****${key.slice(-4)}`;
});

export function saveUserAiConfig(cfg: UserAiConfig) {
  userAiConfig.provider = cfg.provider;
  userAiConfig.apiKey = (cfg.apiKey || '').trim();
  userAiConfig.apiUrl = (cfg.apiUrl || '').trim();
  userAiConfig.model = (cfg.model || '').trim();
  persistEncrypted(userAiConfig);
}

export function clearUserAiConfig() {
  userAiConfig.provider = 'deepseek';
  userAiConfig.apiKey = '';
  userAiConfig.apiUrl = 'https://api.deepseek.com/chat/completions';
  userAiConfig.model = 'deepseek-chat';
  localStorage.removeItem(STORAGE_KEY);
}

export function openAiConfigModal() {
  aiConfigModalVisible.value = true;
}
