package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.common.utils.AiProxyUtil;
import com.offerpilot.server.service.AiUsageService;
import com.offerpilot.server.service.PromptConfigService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiConfigController {

    @Autowired
    private AiProxyUtil aiProxyUtil;

    @Autowired
    private AiUsageService aiUsageService;

    @Autowired
    private PromptConfigService promptConfigService;

    private Long extractUserId(HttpServletRequest request) {
        Object uidObj = request != null ? request.getAttribute("userId") : null;
        return (uidObj instanceof Number) ? ((Number) uidObj).longValue() : 1L;
    }

    /**
     * 获取当前登录用户的平台免费体验额度使用情况
     */
    @GetMapping("/quota-status")
    public Result<Map<String, Object>> getQuotaStatus(HttpServletRequest request) {
        return Result.success(aiUsageService.getUserQuotaStatus(extractUserId(request)));
    }

    /**
     * 测试用户自定义 API Key 连通性（仅在内存中发起一次极简握手，绝不落盘存储）
     */
    @PostMapping("/test-key")
    public Result<Map<String, Object>> testUserApiKey(@RequestBody Map<String, String> body) {
        String apiKey = body != null ? body.get("apiKey") : null;
        String apiUrl = body != null ? body.get("apiUrl") : null;
        String model = body != null ? body.get("model") : null;
        return Result.success(aiProxyUtil.testConnection(apiKey, apiUrl, model));
    }

    /**
     * 获取当前用户导入专属 API Key (BYOK) 的 Token 用量监控数据
     */
    @GetMapping("/my-usage")
    public Result<Map<String, Object>> getMyByokUsage(HttpServletRequest request) {
        return Result.success(aiUsageService.getUserByokUsageOverview(extractUserId(request)));
    }

    /**
     * 重置当前用户导入专属 API Key 的 Token 用量统计
     */
    @PostMapping("/my-usage/reset")
    public Result<String> resetMyByokUsage(HttpServletRequest request) {
        aiUsageService.resetUserByokUsageStats(extractUserId(request));
        return Result.success("您的个人 API Token 用量统计已重置");
    }

    /**
     * 获取当前用户的面试官人设与模型推理温度策略
     */
    @GetMapping("/my-strategy")
    public Result<Map<String, Object>> getMyStrategy(HttpServletRequest request) {
        return Result.success(promptConfigService.getUserStrategy(extractUserId(request)));
    }

    /**
     * 保存当前用户的面试官人设与模型推理温度策略
     */
    @PostMapping("/my-strategy")
    public Result<String> saveMyStrategy(HttpServletRequest request, @RequestBody Map<String, Object> body) {
        Long userId = extractUserId(request);
        String persona = body != null && body.get("persona") != null ? String.valueOf(body.get("persona")) : "STANDARD";
        Double temperature = 0.7;
        if (body != null && body.get("temperature") != null) {
            try {
                temperature = Double.parseDouble(String.valueOf(body.get("temperature")));
            } catch (Exception ignored) {}
        }
        promptConfigService.saveUserStrategy(userId, persona, temperature);
        return Result.success("您的专属面试官人设与推理温度已生效");
    }

    /**
     * 恢复当前用户默认的面试官人设与模型推理温度
     */
    @PostMapping("/my-strategy/reset")
    public Result<String> resetMyStrategy(HttpServletRequest request) {
        promptConfigService.resetUserStrategy(extractUserId(request));
        return Result.success("已恢复默认面试官人设与推理温度");
    }
}
