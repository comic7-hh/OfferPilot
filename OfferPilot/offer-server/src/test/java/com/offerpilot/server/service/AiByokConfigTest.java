package com.offerpilot.server.service;

import com.offerpilot.common.utils.AiProxyUtil;
import com.offerpilot.common.utils.AiUserConfigHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiByokConfigTest {

    @AfterEach
    void tearDown() {
        AiUserConfigHolder.clear();
    }

    @Test
    void holderStoresAndClearsThreadLocalConfig() {
        assertFalse(AiUserConfigHolder.hasUserApiKey());
        AiUserConfigHolder.set(" sk-test-123456 ", " https://api.siliconflow.cn/v1 ", " deepseek-ai/DeepSeek-V3 ");
        assertTrue(AiUserConfigHolder.hasUserApiKey());
        assertEquals("sk-test-123456", AiUserConfigHolder.get().getApiKey());
        assertEquals("https://api.siliconflow.cn/v1", AiUserConfigHolder.get().getApiUrl());
        assertEquals("deepseek-ai/DeepSeek-V3", AiUserConfigHolder.get().getModel());

        AiUserConfigHolder.clear();
        assertFalse(AiUserConfigHolder.hasUserApiKey());
        assertNull(AiUserConfigHolder.get());
    }

    @Test
    void normalizeChatUrlAppendsChatCompletionsWhenMissing() {
        AiProxyUtil util = new AiProxyUtil();
        assertEquals(
                "https://api.deepseek.com/chat/completions",
                util.normalizeChatUrl("https://api.deepseek.com/")
        );
        assertEquals(
                "https://api.siliconflow.cn/v1/chat/completions",
                util.normalizeChatUrl("https://api.siliconflow.cn/v1")
        );
        assertEquals(
                "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
                util.normalizeChatUrl("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions/")
        );
    }
}
