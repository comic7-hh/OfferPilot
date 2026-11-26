package com.offerpilot.common.utils;

import cn.hutool.core.util.StrUtil;

/**
 * 线程级用户自带 API Key (BYOK) 上下文持有器。
 * 遵循零落盘隐私设计：仅在单次 HTTP 请求周期内驻留内存，请求结束后立即销毁。
 */
public class AiUserConfigHolder {

    private static final ThreadLocal<UserAiConfig> CONTEXT = new ThreadLocal<>();

    public static void set(String apiKey, String apiUrl, String model) {
        if (StrUtil.isBlank(apiKey)) {
            CONTEXT.remove();
            return;
        }
        CONTEXT.set(new UserAiConfig(
                apiKey.trim(),
                StrUtil.isNotBlank(apiUrl) ? apiUrl.trim() : null,
                StrUtil.isNotBlank(model) ? model.trim() : null
        ));
    }

    public static UserAiConfig get() {
        return CONTEXT.get();
    }

    public static boolean hasUserApiKey() {
        UserAiConfig cfg = CONTEXT.get();
        return cfg != null && StrUtil.isNotBlank(cfg.getApiKey());
    }

    public static void clear() {
        CONTEXT.remove();
    }

    public static class UserAiConfig {
        private final String apiKey;
        private final String apiUrl;
        private final String model;

        public UserAiConfig(String apiKey, String apiUrl, String model) {
            this.apiKey = apiKey;
            this.apiUrl = apiUrl;
            this.model = model;
        }

        public String getApiKey() {
            return apiKey;
        }

        public String getApiUrl() {
            return apiUrl;
        }

        public String getModel() {
            return model;
        }
    }
}
