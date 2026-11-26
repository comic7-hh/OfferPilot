package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.server.service.InterviewReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class InterviewReportController {
    private final InterviewReportService reports;
    // Keep the same identity convention as the existing resume/job/interview modules.
    private Long user(Long id) { return id == null ? 1L : id; }
    @GetMapping
    public Result<?> list(@RequestAttribute(value="userId", required=false) Long id) {
        return Result.success(reports.list(user(id)));
    }
    @GetMapping("/{sessionId}")
    public Result<?> detail(@RequestAttribute(value="userId", required=false) Long id,
                            @PathVariable("sessionId") Long sessionId) {
        return Result.success(reports.detail(user(id), sessionId));
    }
}
