package com.offerpilot.common.utils;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.offerpilot.common.exception.BaseException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Component
public class AiProxyUtil {

    @Value("${ai.proxy.api-key:}")
    private String apiKey;

    @Value("${ai.proxy.url:https://api.deepseek.com/chat/completions}")
    private String apiUrl;

    @Value("${ai.proxy.model:deepseek-chat}")
    private String model;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AiUsageRecorder usageRecorder;

    /**
     * 发送纯文本到大模型 (支持 BYOK 用户自定义 Key 优先调度 + 平台免费体验额度兜底)
     */
    public String generateContent(String prompt) {
        boolean usingUserKey = AiUserConfigHolder.hasUserApiKey();
        if (!usingUserKey && usageRecorder != null) {
            usageRecorder.checkBeforeCall();
        }

        String targetKey = resolveApiKey(usingUserKey);
        String targetUrl = resolveApiUrl(usingUserKey);
        String targetModel = resolveModel(usingUserKey);

        JSONObject payload = new JSONObject();
        payload.set("model", targetModel);
        if (usageRecorder != null && usageRecorder.getTemperature() != null) {
            payload.set("temperature", usageRecorder.getTemperature());
        }

        JSONArray messages = new JSONArray();
        JSONObject message = new JSONObject();
        message.set("role", "user");
        message.set("content", prompt);
        messages.add(message);

        payload.set("messages", messages);

        String response = HttpRequest.post(targetUrl)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + targetKey)
                .body(payload.toString())
                .timeout(60000)
                .execute().body();

        return extractTextFromResponse(response, prompt, usingUserKey);
    }

    /**
     * 多模态视觉解析：发送图片给大模型 (使用 OpenAI Vision 格式)
     */
    public String generateContentWithImage(String prompt, String mimeType, String base64Data) {
        boolean usingUserKey = AiUserConfigHolder.hasUserApiKey();
        if (!usingUserKey && usageRecorder != null) {
            usageRecorder.checkBeforeCall();
        }

        String targetKey = resolveApiKey(usingUserKey);
        String targetUrl = resolveApiUrl(usingUserKey);
        String targetModel = resolveModel(usingUserKey);

        JSONObject payload = new JSONObject();
        payload.set("model", targetModel);
        if (usageRecorder != null && usageRecorder.getTemperature() != null) {
            payload.set("temperature", usageRecorder.getTemperature());
        }

        JSONArray messages = new JSONArray();
        JSONObject message = new JSONObject();
        message.set("role", "user");

        JSONArray contentArray = new JSONArray();

        // 1. 文本部分
        JSONObject textContent = new JSONObject();
        textContent.set("type", "text");
        textContent.set("text", prompt);
        contentArray.add(textContent);

        // 2. 图片部分
        JSONObject imageContent = new JSONObject();
        imageContent.set("type", "image_url");
        JSONObject imageUrlObj = new JSONObject();
        imageUrlObj.set("url", "data:" + mimeType + ";base64," + base64Data);
        imageContent.set("image_url", imageUrlObj);
        contentArray.add(imageContent);

        message.set("content", contentArray);
        messages.add(message);
        payload.set("messages", messages);

        String response = HttpRequest.post(targetUrl)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + targetKey)
                .body(payload.toString())
                .timeout(120000)
                .execute().body();

        return extractTextFromResponse(response, prompt, usingUserKey);
    }

    /**
     * 测试用户自定义 API Key 的连通性（极简握手，绝不落盘）
     */
    public Map<String, Object> testConnection(String customApiKey, String customApiUrl, String customModel) {
        if (StrUtil.isBlank(customApiKey)) {
            throw new BaseException("请输入有效的 API Key");
        }
        String targetKey = customApiKey.trim();
        String targetUrl = normalizeChatUrl(customApiUrl);
        String targetModel = StrUtil.isNotBlank(customModel) ? customModel.trim() : this.model;

        JSONObject payload = new JSONObject();
        payload.set("model", targetModel);
        payload.set("max_tokens", 8);
        payload.set("temperature", 0.1);

        JSONArray messages = new JSONArray();
        JSONObject msg = new JSONObject();
        msg.set("role", "user");
        msg.set("content", "Reply with OK");
        messages.add(msg);
        payload.set("messages", messages);

        long start = System.currentTimeMillis();
        String response;
        try {
            response = HttpRequest.post(targetUrl)
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + targetKey)
                    .body(payload.toString())
                    .timeout(15000)
                    .execute().body();
        } catch (Exception e) {
            throw new BaseException("无法连接到模型接口 (" + targetUrl + "): " + e.getMessage());
        }
        long latencyMs = System.currentTimeMillis() - start;

        if (StrUtil.isBlank(response)) {
            throw new BaseException("模型接口返回为空，请检查接口地址是否正确");
        }

        JSONObject resObj;
        try {
            resObj = JSONUtil.parseObj(response);
        } catch (Exception e) {
            throw new BaseException("接口返回非标准 JSON 格式，请检查 Base URL 是否兼容 OpenAI 协议");
        }

        if (resObj.containsKey("error")) {
            JSONObject err = resObj.getJSONObject("error");
            String errMsg = err != null ? err.getStr("message", response) : response;
            throw new BaseException("密钥验证未通过: " + errMsg);
        }

        if (!resObj.containsKey("choices")) {
            throw new BaseException("未收到有效的模型响应: " + StrUtil.sub(response, 0, 200));
        }

        String reply = resObj.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getStr("content", "OK");

        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("model", resObj.getStr("model", targetModel));
        result.put("endpoint", targetUrl);
        result.put("latencyMs", latencyMs);
        result.put("reply", reply.trim());
        return result;
    }

    public String normalizeChatUrl(String rawUrl) {
        if (StrUtil.isBlank(rawUrl)) {
            return this.apiUrl;
        }
        String clean = rawUrl.trim();
        while (clean.endsWith("/")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        if (clean.endsWith("/chat/completions")) {
            return clean;
        }
        return clean + "/chat/completions";
    }

    private String resolveApiKey(boolean usingUserKey) {
        if (usingUserKey) {
            return AiUserConfigHolder.get().getApiKey();
        }
        if (StrUtil.isBlank(this.apiKey)
                || this.apiKey.contains("REPLACE_WITH")
                || this.apiKey.contains("YOUR_")) {
            throw new BaseException("[NEED_API_KEY] 系统暂未开启公共密钥，请点击右上角【🔑 API 密钥设置】填入您的专属 API Key 后使用");
        }
        return this.apiKey.trim();
    }

    private String resolveApiUrl(boolean usingUserKey) {
        if (usingUserKey && StrUtil.isNotBlank(AiUserConfigHolder.get().getApiUrl())) {
            return normalizeChatUrl(AiUserConfigHolder.get().getApiUrl());
        }
        return this.apiUrl;
    }

    private String resolveModel(boolean usingUserKey) {
        if (usingUserKey && StrUtil.isNotBlank(AiUserConfigHolder.get().getModel())) {
            return AiUserConfigHolder.get().getModel().trim();
        }
        return this.model;
    }

    private String extractTextFromResponse(String response, String prompt, boolean usingUserKey) {
        if (response == null || response.isEmpty()) return null;
        try {
            JSONObject resObj = JSONUtil.parseObj(response);
            if (resObj.containsKey("choices")) {
                String content = resObj.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getStr("content");
                if (usageRecorder != null) {
                    int tokens = extractTokens(resObj, prompt, content);
                    if (usingUserKey) {
                        usageRecorder.recordUserByokUsage(tokens);
                    } else {
                        usageRecorder.record(tokens);
                    }
                }
                return content;
            }
            if (resObj.containsKey("error")) {
                String errMsg = resObj.getJSONObject("error").getStr("message");
                if (usingUserKey) {
                    throw new BaseException("[NEED_API_KEY] 您的自定义 API Key 调用失败: " + errMsg + "（请检查右上角【🔑 API 密钥设置】）");
                }
                throw new BaseException("AI 接口报错: " + errMsg);
            }
        } catch (BaseException be) {
            throw be;
        } catch (Exception e) {
            System.err.println("解析 AI 响应失败: " + response);
            throw e;
        }
        return null;
    }

    private int extractTokens(JSONObject resObj, String prompt, String reply) {
        if (resObj != null && resObj.containsKey("usage")) {
            Integer t = resObj.getJSONObject("usage").getInt("total_tokens");
            if (t != null && t > 0) return t;
        }
        int promptLen = prompt != null ? prompt.length() : 0;
        int replyLen = reply != null ? reply.length() : 0;
        return Math.max(10, (promptLen + replyLen) / 2);
    }
}
