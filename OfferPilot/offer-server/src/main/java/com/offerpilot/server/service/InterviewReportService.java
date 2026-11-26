package com.offerpilot.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.pojo.entity.InterviewSession;
import com.offerpilot.server.mapper.InterviewSessionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
@RequiredArgsConstructor
public class InterviewReportService {
    private final InterviewSessionMapper sessions;
    private final InterviewService interviews;
    private final ObjectMapper json;

    public List<ObjectNode> list(Long userId) {
        return sessions.selectList(new LambdaQueryWrapper<InterviewSession>()
                .eq(InterviewSession::getUserId, userId).eq(InterviewSession::getStatus, "COMPLETED")
                .orderByDesc(InterviewSession::getUpdatedAt).orderByDesc(InterviewSession::getId).last("LIMIT 100"))
                .stream().map(this::summary).toList();
    }

    public ObjectNode detail(Long userId, Long id) {
        ObjectNode report = interviews.detail(userId, id); // Enforces record ownership.
        if (!"COMPLETED".equals(report.path("status").asText())) throw new BaseException("完成面试后才能查看报告");
        JsonNode questions = report.path("questions");
        if (!questions.isArray() || questions.isEmpty() || questions.size() != report.path("questionCount").asInt())
            throw new BaseException("面试报告数据不完整");
        enrichRubricsFromSession(id, (ArrayNode) questions);
        Map<String, List<Integer>> scores = new LinkedHashMap<>();
        List<JsonNode> ordered = new ArrayList<>();
        for (JsonNode q : questions) {
            int score = validScore(q);
            scores.computeIfAbsent(q.path("category").asText("综合"), key -> new ArrayList<>()).add(score);
            ordered.add(q);
        }
        ArrayNode categories = report.putArray("categories");
        scores.forEach((name, values) -> {
            ObjectNode category = categories.addObject();
            category.put("name", name); category.put("questionCount", values.size());
            category.put("score", Math.round(values.stream().mapToInt(Integer::intValue).average().orElse(0)));
        });
        ordered.sort(Comparator.comparingInt(q -> q.path("feedback").path("score").intValue()));
        ArrayNode focus = report.putArray("focusQuestions");
        ordered.stream().limit(3).forEach(q -> focus.add(q.path("index").intValue()));
        report.put("scoreMethod", "各题得分的算术平均，四舍五入；分类得分为该分类题目均分。AI 评分仅供练习参考。");
        return report;
    }

    private ObjectNode summary(InterviewSession s) {
        try {
            JsonNode questions = json.readTree(s.getPayload()).path("questions");
            if (!questions.isArray() || questions.size() != s.getQuestionCount() || questions.isEmpty())
                throw new BaseException("面试报告数据不完整");
            int sum = 0;
            for (JsonNode q : questions) sum += validScore(q);
            ObjectNode result = json.createObjectNode();
            result.put("id", s.getId()); result.put("jobName", s.getJobName()); result.put("resumeTitle", s.getResumeTitle());
            result.put("difficulty", s.getDifficulty()); result.put("questionCount", s.getQuestionCount());
            result.put("averageScore", Math.round((float) sum / questions.size()));
            result.put("createdAt", s.getCreatedAt().toString());
            result.put("completedAt", (s.getUpdatedAt() == null ? s.getCreatedAt() : s.getUpdatedAt()).toString());
            return result;
        } catch (BaseException e) { throw e; }
        catch (Exception e) { throw new BaseException("面试报告读取失败"); }
    }

    private void enrichRubricsFromSession(Long id, ArrayNode reportQuestions) {
        try {
            InterviewSession rawSession = sessions.selectById(id);
            if (rawSession == null || rawSession.getPayload() == null) return;
            JsonNode storedQuestions = json.readTree(rawSession.getPayload()).path("questions");
            if (!storedQuestions.isArray()) return;
            for (int i = 0; i < reportQuestions.size() && i < storedQuestions.size(); i++) {
                JsonNode rubricNode = storedQuestions.get(i).path("rubric");
                if (rubricNode.isTextual() && !rubricNode.asText().isBlank()) {
                    ((ObjectNode) reportQuestions.get(i)).put("rubric", rubricNode.asText());
                }
            }
        } catch (Exception ignored) {
        }
    }

    private int validScore(JsonNode q) {
        JsonNode score = q.path("feedback").path("score");
        if (!score.isIntegralNumber() || !score.canConvertToInt() || score.intValue() < 0 || score.intValue() > 100)
            throw new BaseException("面试评分数据不完整");
        return score.intValue();
    }
}
