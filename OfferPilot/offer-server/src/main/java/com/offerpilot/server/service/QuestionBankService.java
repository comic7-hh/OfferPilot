package com.offerpilot.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.pojo.entity.InterviewQuestionBank;
import com.offerpilot.pojo.entity.InterviewSession;
import com.offerpilot.server.mapper.InterviewQuestionBankMapper;
import com.offerpilot.server.mapper.InterviewSessionMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class QuestionBankService {
    private final InterviewQuestionBankMapper bankMapper;
    private final InterviewSessionMapper sessionMapper;
    private final ObjectMapper json;

    public record CollectSingle(Long sessionId, Integer questionIndex) {}
    public record CollectSession(Long sessionId, Integer maxScore) {}
    public record UpdateItem(Boolean mastered, String userNote) {}

    public List<InterviewQuestionBank> list(Long userId, Boolean mastered, String keyword) {
        LambdaQueryWrapper<InterviewQuestionBank> query = new LambdaQueryWrapper<InterviewQuestionBank>()
                .eq(InterviewQuestionBank::getUserId, userId);
        if (mastered != null) {
            query.eq(InterviewQuestionBank::getMastered, mastered);
        }
        query.orderByAsc(InterviewQuestionBank::getMastered)
                .orderByDesc(InterviewQuestionBank::getUpdatedAt)
                .orderByDesc(InterviewQuestionBank::getId)
                .last("LIMIT 200");
        List<InterviewQuestionBank> items = bankMapper.selectList(query);
        if (keyword == null || keyword.isBlank()) {
            return items;
        }
        String kw = keyword.trim().toLowerCase(Locale.ROOT);
        return items.stream().filter(item ->
                contains(item.getJobName(), kw) ||
                contains(item.getCategory(), kw) ||
                contains(item.getQuestion(), kw) ||
                contains(item.getUserNote(), kw)
        ).toList();
    }

    public InterviewQuestionBank collectSingle(Long userId, CollectSingle input) {
        require(input != null && input.sessionId() != null && input.questionIndex() != null && input.questionIndex() >= 0,
                "请选择有效的面试题目进行收藏");
        InterviewSession session = ownedSession(userId, input.sessionId());
        JsonNode questions = readQuestions(session);
        int idx = input.questionIndex();
        require(idx < questions.size(), "题目序号超出范围");
        JsonNode q = questions.get(idx);
        require(q.path("feedback").isObject(), "请先完成该题作答与评估后再收入错题本");
        return upsertQuestion(userId, session, idx, q).item();
    }

    public ObjectNode collectWeakFromSession(Long userId, CollectSession input) {
        require(input != null && input.sessionId() != null, "请指定面试场次");
        InterviewSession session = ownedSession(userId, input.sessionId());
        JsonNode questions = readQuestions(session);
        int threshold = (input.maxScore() != null && input.maxScore() >= 0 && input.maxScore() <= 100) ? input.maxScore() : 80;

        List<Integer> answeredIndices = new ArrayList<>();
        List<Integer> targetIndices = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            JsonNode q = questions.get(i);
            if (q.path("feedback").isObject()) {
                answeredIndices.add(i);
                if (q.path("feedback").path("score").asInt(100) < threshold) {
                    targetIndices.add(i);
                }
            }
        }
        require(!answeredIndices.isEmpty(), "该场次暂无已评估题目可收录");
        if (targetIndices.isEmpty()) {
            answeredIndices.sort(Comparator.comparingInt(i -> questions.get(i).path("feedback").path("score").asInt(100)));
            targetIndices.add(answeredIndices.get(0));
        }

        int addedCount = 0;
        for (int idx : targetIndices) {
            if (upsertQuestion(userId, session, idx, questions.get(idx)).newlyCreated()) {
                addedCount++;
            }
        }
        ObjectNode out = json.createObjectNode();
        out.put("addedCount", addedCount);
        out.put("totalSelected", targetIndices.size());
        return out;
    }

    public InterviewQuestionBank update(Long userId, Long itemId, UpdateItem input) {
        require(input != null, "更新参数不能为空");
        InterviewQuestionBank item = ownedItem(userId, itemId);
        if (input.mastered() != null) {
            item.setMastered(input.mastered());
        }
        if (input.userNote() != null) {
            String trimmed = input.userNote().trim();
            require(trimmed.length() <= 2000, "个人复盘笔记不能超过 2000 字");
            item.setUserNote(trimmed);
        }
        item.setUpdatedAt(LocalDateTime.now());
        bankMapper.updateById(item);
        return item;
    }

    public void delete(Long userId, Long itemId) {
        InterviewQuestionBank item = ownedItem(userId, itemId);
        bankMapper.deleteById(item.getId());
    }

    private record UpsertResult(InterviewQuestionBank item, boolean newlyCreated) {}

    private UpsertResult upsertQuestion(Long userId, InterviewSession session, int idx, JsonNode q) {
        InterviewQuestionBank existing = bankMapper.selectOne(new LambdaQueryWrapper<InterviewQuestionBank>()
                .eq(InterviewQuestionBank::getUserId, userId)
                .eq(InterviewQuestionBank::getSessionId, session.getId())
                .eq(InterviewQuestionBank::getQuestionIndex, idx));
        JsonNode fb = q.path("feedback");
        LocalDateTime now = LocalDateTime.now();
        if (existing != null) {
            existing.setSourceScore(fb.path("score").asInt(0));
            existing.setUserAnswer(q.path("answer").asText(""));
            existing.setImprovements(fb.path("improvements").asText(""));
            existing.setSampleAnswer(fb.path("sampleAnswer").asText(""));
            existing.setUpdatedAt(now);
            bankMapper.updateById(existing);
            return new UpsertResult(existing, false);
        }
        InterviewQuestionBank entity = new InterviewQuestionBank();
        entity.setUserId(userId);
        entity.setSessionId(session.getId());
        entity.setQuestionIndex(idx);
        entity.setJobName(Objects.toString(session.getJobName(), "目标岗位"));
        entity.setCategory(q.path("category").asText("综合考察"));
        entity.setIsFollowUp(q.path("isFollowUp").asBoolean(false));
        entity.setSourceScore(fb.path("score").asInt(0));
        entity.setQuestion(q.path("question").asText(""));
        entity.setUserAnswer(q.path("answer").asText(""));
        entity.setImprovements(fb.path("improvements").asText(""));
        entity.setSampleAnswer(fb.path("sampleAnswer").asText(""));
        entity.setUserNote("");
        entity.setMastered(false);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            bankMapper.insert(entity);
            return new UpsertResult(entity, true);
        } catch (DuplicateKeyException e) {
            InterviewQuestionBank saved = bankMapper.selectOne(new LambdaQueryWrapper<InterviewQuestionBank>()
                    .eq(InterviewQuestionBank::getUserId, userId)
                    .eq(InterviewQuestionBank::getSessionId, session.getId())
                    .eq(InterviewQuestionBank::getQuestionIndex, idx));
            if (saved == null) throw e;
            return new UpsertResult(saved, false);
        }
    }

    private InterviewSession ownedSession(Long userId, Long sessionId) {
        InterviewSession s = sessionMapper.selectById(sessionId);
        require(s != null && Objects.equals(s.getUserId(), userId), "面试场次不存在或无权访问");
        return s;
    }

    private InterviewQuestionBank ownedItem(Long userId, Long itemId) {
        InterviewQuestionBank item = bankMapper.selectById(itemId);
        require(item != null && Objects.equals(item.getUserId(), userId), "错题记录不存在或无权访问");
        return item;
    }

    private JsonNode readQuestions(InterviewSession session) {
        try {
            JsonNode root = json.readTree(session.getPayload());
            JsonNode questions = root.path("questions");
            require(questions.isArray(), "面试题目数据异常");
            return questions;
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new BaseException("面试记录读取失败");
        }
    }

    private boolean contains(String source, String keywordLower) {
        return source != null && source.toLowerCase(Locale.ROOT).contains(keywordLower);
    }

    private void require(boolean condition, String message) {
        if (!condition) throw new BaseException(message);
    }
}
