package com.offerpilot.server.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.server.service.AiUsageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
public class AiUsageServiceImpl implements AiUsageService {

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Value("${ai.proxy.api-key:}")
    private String apiKey;

    public static final String KEY_TOTAL_CALLS = "ai:usage:total:calls";
    public static final String KEY_TOTAL_TOKENS = "ai:usage:total:tokens";
    public static final String KEY_DAILY_PREFIX = "ai:usage:daily:";
    public static final String KEY_USER_PREFIX = "ai:usage:user:";
    public static final String KEY_USER_BYOK_PREFIX = "ai:byok:user:";

    public static final String KEY_QUOTA_DAILY = "sys:config:ai:daily_token_quota";
    public static final String KEY_LIMIT_USER_DAILY = "sys:config:ai:user_daily_call_limit";
    public static final String KEY_COST_PER_K = "sys:config:ai:cost_per_k_tokens";

    public static final long DEFAULT_DAILY_QUOTA = 500000L;
    public static final long DEFAULT_USER_CALL_LIMIT = 1L;
    public static final double DEFAULT_COST_PER_K = 0.002;

    @Override
    public void record(int tokens) {
        try {
            int t = Math.max(0, tokens);
            redisTemplate.opsForValue().increment(KEY_TOTAL_CALLS, 1);
            redisTemplate.opsForValue().increment(KEY_TOTAL_TOKENS, t);

            String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
            redisTemplate.opsForValue().increment(KEY_DAILY_PREFIX + today + ":calls", 1);
            redisTemplate.opsForValue().increment(KEY_DAILY_PREFIX + today + ":tokens", t);

            Long userId = currentRequestUserId();
            if (userId != null) {
                String userCallKey = KEY_USER_PREFIX + userId + ":" + today + ":calls";
                redisTemplate.opsForValue().increment(userCallKey, 1);
                redisTemplate.expire(userCallKey, java.time.Duration.ofDays(2));
            }
        } catch (Exception e) {
            log.warn("记录 AI 用量至 Redis 失败: {}", e.getMessage());
        }
    }

    @Override
    public void checkBeforeCall() {
        try {
            String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
            long todayTokens = parseLong(redisTemplate.opsForValue().get(KEY_DAILY_PREFIX + today + ":tokens"));
            String quotaStr = redisTemplate.opsForValue().get(KEY_QUOTA_DAILY);
            long dailyTokenQuota = StrUtil.isNotBlank(quotaStr) ? Long.parseLong(quotaStr) : DEFAULT_DAILY_QUOTA;
            if (dailyTokenQuota > 0 && todayTokens >= dailyTokenQuota) {
                throw new BaseException("今日全站 AI Token 预算已达上限(" + dailyTokenQuota + " Tokens)，请联系管理员调整额度或明日再试");
            }
        } catch (BaseException be) {
            throw be;
        } catch (Exception e) {
            log.warn("校验全站 Token 预算异常: {}", e.getMessage());
        }
        Long userId = currentRequestUserId();
        if (userId != null) {
            checkUserQuota(userId);
        }
    }

    @Override
    public void recordUserByokUsage(int tokens) {
        try {
            Long userId = currentRequestUserId();
            if (userId == null) return;
            int t = Math.max(0, tokens);
            String basePrefix = KEY_USER_BYOK_PREFIX + userId + ":";
            String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);

            redisTemplate.opsForValue().increment(basePrefix + "total:calls", 1);
            redisTemplate.opsForValue().increment(basePrefix + "total:tokens", t);
            redisTemplate.opsForValue().increment(basePrefix + "daily:" + today + ":calls", 1);
            redisTemplate.opsForValue().increment(basePrefix + "daily:" + today + ":tokens", t);
        } catch (Exception e) {
            log.warn("记录用户 BYOK Token 用量失败: {}", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> getUserByokUsageOverview(Long userId) {
        Long uid = userId != null ? userId : 1L;
        String basePrefix = KEY_USER_BYOK_PREFIX + uid + ":";
        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);

        long todayCalls = parseLong(redisTemplate.opsForValue().get(basePrefix + "daily:" + today + ":calls"));
        long todayTokens = parseLong(redisTemplate.opsForValue().get(basePrefix + "daily:" + today + ":tokens"));
        long totalCalls = parseLong(redisTemplate.opsForValue().get(basePrefix + "total:calls"));
        long totalTokens = parseLong(redisTemplate.opsForValue().get(basePrefix + "total:tokens"));

        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate d = LocalDate.now().minusDays(i);
            String dayKey = d.format(DateTimeFormatter.BASIC_ISO_DATE);
            String dayLabel = d.format(DateTimeFormatter.ofPattern("MM-dd"));

            long dCalls = parseLong(redisTemplate.opsForValue().get(basePrefix + "daily:" + dayKey + ":calls"));
            long dTokens = parseLong(redisTemplate.opsForValue().get(basePrefix + "daily:" + dayKey + ":tokens"));

            Map<String, Object> point = new HashMap<>();
            point.put("date", dayLabel);
            point.put("fullDate", d.toString());
            point.put("calls", dCalls);
            point.put("tokens", dTokens);
            trend.add(point);
        }

        Map<String, Object> res = new HashMap<>();
        res.put("todayCalls", todayCalls);
        res.put("todayTokens", todayTokens);
        res.put("totalCalls", totalCalls);
        res.put("totalTokens", totalTokens);
        res.put("trend", trend);
        return res;
    }

    @Override
    public void resetUserByokUsageStats(Long userId) {
        if (userId == null) return;
        String basePrefix = KEY_USER_BYOK_PREFIX + userId + ":";
        redisTemplate.delete(basePrefix + "total:calls");
        redisTemplate.delete(basePrefix + "total:tokens");
        for (int i = 0; i < 30; i++) {
            String dayKey = LocalDate.now().minusDays(i).format(DateTimeFormatter.BASIC_ISO_DATE);
            redisTemplate.delete(basePrefix + "daily:" + dayKey + ":calls");
            redisTemplate.delete(basePrefix + "daily:" + dayKey + ":tokens");
        }
    }

    @Override
    public Double getTemperature() {
        try {
            Long userId = currentRequestUserId();
            if (userId != null) {
                String userTemp = redisTemplate.opsForValue().get(PromptConfigServiceImpl.KEY_USER_TEMP_PREFIX + userId);
                if (StrUtil.isNotBlank(userTemp)) {
                    double uVal = Double.parseDouble(userTemp.trim());
                    if (uVal >= 0.0 && uVal <= 2.0) return uVal;
                }
            }
            String temp = redisTemplate.opsForValue().get(PromptConfigServiceImpl.KEY_TEMPERATURE);
            if (StrUtil.isNotBlank(temp)) {
                double val = Double.parseDouble(temp.trim());
                if (val >= 0.0 && val <= 2.0) return val;
            }
        } catch (Exception ignored) {
        }
        return 0.7;
    }

    private Long currentRequestUserId() {
        try {
            org.springframework.web.context.request.ServletRequestAttributes attrs =
                    (org.springframework.web.context.request.ServletRequestAttributes)
                            org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                Object uid = attrs.getRequest().getAttribute("userId");
                if (uid instanceof Number) return ((Number) uid).longValue();
                if (uid != null) return Long.parseLong(String.valueOf(uid));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @Override
    public void checkUserQuota(Long userId) {
        if (userId == null) return;
        try {
            String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
            String callsStr = redisTemplate.opsForValue().get(KEY_USER_PREFIX + userId + ":" + today + ":calls");
            String limitStr = redisTemplate.opsForValue().get(KEY_LIMIT_USER_DAILY);
            long limit = StrUtil.isNotBlank(limitStr) ? Long.parseLong(limitStr) : DEFAULT_USER_CALL_LIMIT;

            if (limit <= 0) {
                throw new BaseException("[NEED_API_KEY] 平台当前已关闭公共免费额度，请点击右上角【🔑 API 密钥设置】导入您的专属 API Key 后使用");
            }
            long used = parseLong(callsStr);
            if (used >= limit) {
                throw new BaseException("[NEED_API_KEY] 您今日的平台免费体验额度（" + limit + "次/日）已用完，请点击右上角【🔑 API 密钥设置】导入您的专属 API Key 即可无限畅享全部功能！");
            }
        } catch (BaseException be) {
            throw be;
        } catch (Exception e) {
            log.warn("校验用户配额异常: {}", e.getMessage());
        }
    }

    @Override
    public Map<String, Object> getUserQuotaStatus(Long userId) {
        Map<String, Object> res = new HashMap<>();
        long limit = DEFAULT_USER_CALL_LIMIT;
        long used = 0L;
        try {
            String limitStr = redisTemplate.opsForValue().get(KEY_LIMIT_USER_DAILY);
            if (StrUtil.isNotBlank(limitStr)) {
                limit = Long.parseLong(limitStr.trim());
            }
            if (userId != null) {
                String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
                String callsStr = redisTemplate.opsForValue().get(KEY_USER_PREFIX + userId + ":" + today + ":calls");
                used = parseLong(callsStr);
            }
        } catch (Exception e) {
            log.warn("查询用户免费额度状态失败: {}", e.getMessage());
        }
        res.put("dailyFreeLimit", Math.max(0L, limit));
        res.put("todayUsedCalls", Math.max(0L, used));
        res.put("remainingFreeCalls", Math.max(0L, limit - used));
        return res;
    }

    @Override
    public Map<String, Object> getUsageOverview() {
        String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);

        long todayCalls = parseLong(redisTemplate.opsForValue().get(KEY_DAILY_PREFIX + today + ":calls"));
        long todayTokens = parseLong(redisTemplate.opsForValue().get(KEY_DAILY_PREFIX + today + ":tokens"));
        long totalCalls = parseLong(redisTemplate.opsForValue().get(KEY_TOTAL_CALLS));
        long totalTokens = parseLong(redisTemplate.opsForValue().get(KEY_TOTAL_TOKENS));

        String quotaStr = redisTemplate.opsForValue().get(KEY_QUOTA_DAILY);
        long dailyTokenQuota = StrUtil.isNotBlank(quotaStr) ? Long.parseLong(quotaStr) : DEFAULT_DAILY_QUOTA;

        String limitStr = redisTemplate.opsForValue().get(KEY_LIMIT_USER_DAILY);
        long userDailyCallLimit = StrUtil.isNotBlank(limitStr) ? Long.parseLong(limitStr) : DEFAULT_USER_CALL_LIMIT;

        String costStr = redisTemplate.opsForValue().get(KEY_COST_PER_K);
        double costPerKTokens = StrUtil.isNotBlank(costStr) ? Double.parseDouble(costStr) : DEFAULT_COST_PER_K;

        double todayCost = (todayTokens / 1000.0) * costPerKTokens;
        double totalCost = (totalTokens / 1000.0) * costPerKTokens;
        double quotaUsagePercent = dailyTokenQuota > 0 ? (todayTokens * 100.0 / dailyTokenQuota) : 0.0;
        quotaUsagePercent = Math.round(quotaUsagePercent * 10.0) / 10.0;

        String quotaStatus = "HEALTHY";
        if (quotaUsagePercent >= 100.0) {
            quotaStatus = "EXCEEDED";
        } else if (quotaUsagePercent >= 80.0) {
            quotaStatus = "WARNING";
        }

        // 近 7 天趋势
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate d = LocalDate.now().minusDays(i);
            String dayKey = d.format(DateTimeFormatter.BASIC_ISO_DATE);
            String dayLabel = d.format(DateTimeFormatter.ofPattern("MM-dd"));

            long dCalls = parseLong(redisTemplate.opsForValue().get(KEY_DAILY_PREFIX + dayKey + ":calls"));
            long dTokens = parseLong(redisTemplate.opsForValue().get(KEY_DAILY_PREFIX + dayKey + ":tokens"));
            double dCost = Math.round(((dTokens / 1000.0) * costPerKTokens) * 10000.0) / 10000.0;

            Map<String, Object> point = new HashMap<>();
            point.put("date", dayLabel);
            point.put("fullDate", d.toString());
            point.put("calls", dCalls);
            point.put("tokens", dTokens);
            point.put("cost", dCost);
            trend.add(point);
        }

        Map<String, Object> res = new HashMap<>();
        res.put("todayCalls", todayCalls);
        res.put("todayTokens", todayTokens);
        res.put("todayCost", Math.round(todayCost * 10000.0) / 10000.0);
        res.put("totalCalls", totalCalls);
        res.put("totalTokens", totalTokens);
        res.put("totalCost", Math.round(totalCost * 10000.0) / 10000.0);
        res.put("dailyTokenQuota", dailyTokenQuota);
        res.put("userDailyCallLimit", userDailyCallLimit);
        res.put("costPerKTokens", costPerKTokens);
        res.put("quotaUsagePercent", quotaUsagePercent);
        res.put("quotaStatus", quotaStatus);
        res.put("trend", trend);
        res.put("officialBalance", getOfficialBalance());
        return res;
    }

    @Override
    public Map<String, Object> getOfficialBalance() {
        Map<String, Object> result = new HashMap<>();
        try {
            String key = StrUtil.isNotBlank(apiKey) && !apiKey.contains("REPLACE_WITH") ? apiKey : System.getenv("AI_PROXY_API_KEY");
            if (StrUtil.isBlank(key) || key.contains("REPLACE_WITH")) {
                result.put("available", false);
                result.put("msg", "未配置有效的 AI_PROXY_API_KEY");
                return result;
            }

            String response = HttpRequest.get("https://api.deepseek.com/user/balance")
                    .header("Authorization", "Bearer " + key.trim())
                    .header("Accept", "application/json")
                    .timeout(5000)
                    .execute()
                    .body();

            JSONObject json = JSONUtil.parseObj(response);
            boolean isAvailable = json.getBool("is_available", false);
            result.put("available", isAvailable);

            JSONArray balanceInfos = json.getJSONArray("balance_infos");
            if (balanceInfos != null && !balanceInfos.isEmpty()) {
                JSONObject info = balanceInfos.getJSONObject(0);
                result.put("currency", info.getStr("currency", "CNY"));
                result.put("totalBalance", info.getStr("total_balance", "0.00"));
                result.put("toppedUpBalance", info.getStr("topped_up_balance", "0.00"));
                result.put("grantedBalance", info.getStr("granted_balance", "0.00"));
            }
        } catch (Exception e) {
            log.warn("获取 DeepSeek 官方余额失败: {}", e.getMessage());
            result.put("available", false);
            result.put("msg", "连接 DeepSeek 官方接口异常: " + e.getMessage());
        }
        return result;
    }

    @Override
    public void seedBaselineUsage(int calls, int tokens) {
        try {
            int c = Math.max(0, calls);
            int t = Math.max(0, tokens);
            String today = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);

            redisTemplate.opsForValue().set(KEY_DAILY_PREFIX + today + ":calls", String.valueOf(c));
            redisTemplate.opsForValue().set(KEY_DAILY_PREFIX + today + ":tokens", String.valueOf(t));
            redisTemplate.opsForValue().set(KEY_TOTAL_CALLS, String.valueOf(c));
            redisTemplate.opsForValue().set(KEY_TOTAL_TOKENS, String.valueOf(t));
        } catch (Exception e) {
            log.warn("设置用量初始基线失败: {}", e.getMessage());
        }
    }

    @Override
    public void updateQuotaConfig(Map<String, Object> config) {
        if (config == null) return;
        if (config.containsKey("dailyTokenQuota")) {
            redisTemplate.opsForValue().set(KEY_QUOTA_DAILY, String.valueOf(config.get("dailyTokenQuota")));
        }
        if (config.containsKey("userDailyCallLimit")) {
            redisTemplate.opsForValue().set(KEY_LIMIT_USER_DAILY, String.valueOf(config.get("userDailyCallLimit")));
        }
        if (config.containsKey("costPerKTokens")) {
            redisTemplate.opsForValue().set(KEY_COST_PER_K, String.valueOf(config.get("costPerKTokens")));
        }
    }

    @Override
    public void resetUsageStats() {
        redisTemplate.delete(KEY_TOTAL_CALLS);
        redisTemplate.delete(KEY_TOTAL_TOKENS);
        for (int i = 0; i < 30; i++) {
            String dayKey = LocalDate.now().minusDays(i).format(DateTimeFormatter.BASIC_ISO_DATE);
            redisTemplate.delete(KEY_DAILY_PREFIX + dayKey + ":calls");
            redisTemplate.delete(KEY_DAILY_PREFIX + dayKey + ":tokens");
        }
    }

    private long parseLong(String val) {
        if (StrUtil.isBlank(val)) return 0L;
        try {
            return Long.parseLong(val.trim());
        } catch (Exception e) {
            return 0L;
        }
    }
}
