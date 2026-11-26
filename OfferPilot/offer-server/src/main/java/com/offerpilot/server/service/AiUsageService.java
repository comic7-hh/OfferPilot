package com.offerpilot.server.service;

import com.offerpilot.common.utils.AiUsageRecorder;
import java.util.Map;

public interface AiUsageService extends AiUsageRecorder {
    Map<String, Object> getUsageOverview();
    Map<String, Object> getOfficialBalance();
    void seedBaselineUsage(int calls, int tokens);
    void updateQuotaConfig(Map<String, Object> config);
    void resetUsageStats();
    void checkUserQuota(Long userId);
    Map<String, Object> getUserQuotaStatus(Long userId);
    Map<String, Object> getUserByokUsageOverview(Long userId);
    void resetUserByokUsageStats(Long userId);
}
