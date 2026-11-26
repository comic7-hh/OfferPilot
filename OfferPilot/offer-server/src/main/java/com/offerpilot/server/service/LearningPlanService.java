package com.offerpilot.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.pojo.entity.*;
import com.offerpilot.server.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LearningPlanService {
    private final LearningPlanMapper plans;
    private final LearningTaskMapper tasks;
    private final LearningPlanWriter writer;
    private final InterviewReportService reports;
    public record Create(Long sessionId, Integer durationDays, LocalDate startDate) {}

    public LearningPlan create(Long userId, Create input) {
        require(input != null && input.sessionId() != null, "请选择面试报告");
        require(input.durationDays() != null && Set.of(7, 14, 30).contains(input.durationDays()), "计划周期应为 7、14 或 30 天");
        LearningPlan existing = source(userId, input.sessionId());
        if (existing != null) return detail(userId, existing.getId());
        LocalDate start = input.startDate() == null ? today() : input.startDate();
        require(!start.isBefore(today()) && !start.isAfter(today().plusDays(90)), "开始日期应为今天起 90 天内");
        JsonNode report = reports.detail(userId, input.sessionId());
        List<JsonNode> questions = new ArrayList<>();
        report.path("questions").forEach(questions::add);
        require(!questions.isEmpty(), "报告中没有可生成计划的题目");
        questions.sort(Comparator.comparingInt(q -> q.path("feedback").path("score").asInt()));
        LearningPlan plan = new LearningPlan();
        plan.setUserId(userId); plan.setSessionId(input.sessionId());
        plan.setTitle(report.path("jobName").asText() + " · 专项提升计划");
        plan.setStartDate(start); plan.setDurationDays(input.durationDays()); plan.setCreatedAt(LocalDateTime.now());
        List<LearningTask> items = new ArrayList<>();
        // Three rounds put review before practice and delayed retesting; weaker questions come first in each round.
        for (int round = 0; round < 3; round++) for (JsonNode q : questions) {
            LearningTask task = new LearningTask();
            task.setQuestionIndex(q.path("index").asInt()); task.setCategory(q.path("category").asText("综合"));
            task.setSourceScore(q.path("feedback").path("score").asInt()); task.setSortOrder(items.size());
            task.setCompleted(false);
            String stage = List.of("复盘梳理", "专项练习", "表达复测").get(round);
            task.setTitle(stage + " · " + task.getCategory());
            String instructions = switch (round) {
                case 0 -> "重读原题与自己的回答，列出遗漏点并整理一页知识笔记。\n原题：" + q.path("question").asText() +
                        "\n本题改进建议：" + q.path("feedback").path("improvements").asText();
                case 1 -> "围绕以下改进建议完成一个小实验、案例分析或情景演练，记录步骤、结果与边界条件。\n" +
                        q.path("feedback").path("improvements").asText() + "\n验收：能用自己的案例解释一个具体取舍，不虚构经历。";
                default -> "不看参考答案，用 2–3 分钟重新回答原题；对照参考思路列出仍不清楚的点。\n原题：" +
                        q.path("question").asText() + "\n参考思路：" + q.path("feedback").path("sampleAnswer").asText() +
                        "\n验收：回答覆盖关键步骤，能说明原因与结果；之后可回模拟面试再次练习。";
            };
            task.setInstructions(instructions); items.add(task);
        }
        for (int i = 0; i < items.size(); i++) {
            long offset = (long) i * (input.durationDays() - 1) / Math.max(1, items.size() - 1);
            items.get(i).setDueDate(start.plusDays(offset));
        }
        try { writer.create(plan, items); }
        catch (DuplicateKeyException e) {
            // The losing transaction has rolled back before reading the winner.
            LearningPlan saved = source(userId, input.sessionId());
            if (saved == null) throw e;
            return detail(userId, saved.getId());
        }
        return detail(userId, plan.getId());
    }

    public List<LearningPlan> list(Long userId) {
        List<LearningPlan> result = plans.selectList(new LambdaQueryWrapper<LearningPlan>()
                .eq(LearningPlan::getUserId, userId).orderByDesc(LearningPlan::getId).last("LIMIT 50"));
        if (result.isEmpty()) return result;
        Map<Long,List<LearningTask>> grouped = tasks.selectList(new LambdaQueryWrapper<LearningTask>()
                .in(LearningTask::getPlanId, result.stream().map(LearningPlan::getId).toList()))
                .stream().collect(Collectors.groupingBy(LearningTask::getPlanId));
        for (LearningPlan plan : result) enrich(plan, grouped.getOrDefault(plan.getId(), List.of()), false);
        return result;
    }

    public LearningPlan detail(Long userId, Long id) {
        LearningPlan plan = owned(userId, id);
        enrich(plan, tasks.selectList(new LambdaQueryWrapper<LearningTask>().eq(LearningTask::getPlanId, id)
                .orderByAsc(LearningTask::getSortOrder)), true);
        return plan;
    }

    public LearningPlan completeTask(Long userId, Long id, Long taskId, Boolean done) {
        require(done != null, "请指定任务完成状态"); owned(userId, id);
        LearningTask task = tasks.selectById(taskId);
        require(task != null && Objects.equals(task.getPlanId(), id), "任务不存在或不属于此计划");
        tasks.setCompleted(id, taskId, done);
        return detail(userId, id);
    }

    private void enrich(LearningPlan plan, List<LearningTask> items, boolean details) {
        int completed = (int)items.stream().filter(t -> Boolean.TRUE.equals(t.getCompleted())).count();
        int overdue = (int)items.stream().filter(t -> !Boolean.TRUE.equals(t.getCompleted()) && t.getDueDate().isBefore(today())).count();
        plan.setTotalTasks(items.size()); plan.setCompletedTasks(completed); plan.setOverdueTasks(overdue);
        plan.setStatus(!items.isEmpty() && completed == items.size() ? "COMPLETED" : "IN_PROGRESS");
        plan.setTasks(details ? items : null);
    }
    private LearningPlan source(Long userId, Long sessionId) {
        return plans.selectOne(new LambdaQueryWrapper<LearningPlan>().eq(LearningPlan::getUserId, userId)
                .eq(LearningPlan::getSessionId, sessionId));
    }
    private LearningPlan owned(Long userId, Long id) {
        LearningPlan plan = plans.selectById(id);
        require(plan != null && Objects.equals(plan.getUserId(), userId), "学习计划不存在或无权访问"); return plan;
    }
    private LocalDate today() { return LocalDate.now(ZoneId.of("Asia/Shanghai")); }
    private void require(boolean condition, String message) { if (!condition) throw new BaseException(message); }
}
