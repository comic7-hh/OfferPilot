package com.offerpilot.server.service;

import com.offerpilot.pojo.entity.*;
import com.offerpilot.server.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LearningPlanWriter {
    private final LearningPlanMapper plans;
    private final LearningTaskMapper tasks;

    // Separate Spring bean ensures the entire plan is rolled back on failed task inserts.
    @Transactional(rollbackFor = Exception.class)
    public void create(LearningPlan plan, List<LearningTask> items) {
        plans.insert(plan);
        for (LearningTask task : items) { task.setPlanId(plan.getId()); tasks.insert(task); }
    }
}
