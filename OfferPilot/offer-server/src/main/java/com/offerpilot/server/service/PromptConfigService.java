package com.offerpilot.server.service;

import java.util.Map;

public interface PromptConfigService {
    Map<String, Object> getAllConfig();
    void saveAllConfig(Map<String, Object> config);
    void resetToDefault();

    String getInterviewGeneratePrompt();
    String getInterviewEvaluatePrompt();
    String getResumeRevisionPrompt();
    String getJobParsePrompt();

    Map<String, Object> getUserStrategy(Long userId);
    void saveUserStrategy(Long userId, String persona, Double temperature);
    void resetUserStrategy(Long userId);
    String getInterviewGeneratePromptForUser(Long userId);
    String getInterviewEvaluatePromptForUser(Long userId);
}
