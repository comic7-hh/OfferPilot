package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.server.service.LearningPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/learning-plans")
@RequiredArgsConstructor
public class LearningPlanController {
    private final LearningPlanService plans;
    private Long user(Long id) { return id == null ? 1L : id; }
    public record TaskState(Boolean completed) {}
    @GetMapping
    public Result<?> list(@RequestAttribute(value="userId", required=false) Long id) {
        return Result.success(plans.list(user(id)));
    }
    @PostMapping
    public Result<?> create(@RequestAttribute(value="userId", required=false) Long id,
                             @RequestBody LearningPlanService.Create input) {
        return Result.success(plans.create(user(id), input));
    }
    @GetMapping("/{planId}")
    public Result<?> detail(@RequestAttribute(value="userId", required=false) Long id, @PathVariable("planId") Long planId) {
        return Result.success(plans.detail(user(id), planId));
    }
    @PutMapping("/{planId}/tasks/{taskId}")
    public Result<?> task(@RequestAttribute(value="userId", required=false) Long id, @PathVariable("planId") Long planId,
                          @PathVariable("taskId") Long taskId, @RequestBody TaskState state) {
        return Result.success(plans.completeTask(user(id), planId, taskId, state.completed()));
    }
}
