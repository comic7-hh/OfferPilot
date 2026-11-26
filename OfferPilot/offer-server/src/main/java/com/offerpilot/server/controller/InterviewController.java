package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.server.service.InterviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/interviews")
@RequiredArgsConstructor
public class InterviewController {
    private final InterviewService service;
    // Matches the existing local demo identity convention. Not a production auth boundary.
    private Long user(Long id) { return id == null ? 1L : id; }

    @GetMapping
    public Result<?> list(@RequestAttribute(value="userId", required=false) Long id) {
        return Result.success(service.list(user(id)));
    }
    @PostMapping
    public Result<?> start(@RequestAttribute(value="userId", required=false) Long id,
                           @RequestBody InterviewService.Start input) {
        return Result.success(service.start(user(id), input));
    }
    @GetMapping("/{sessionId}")
    public Result<?> detail(@RequestAttribute(value="userId", required=false) Long id, @PathVariable("sessionId") Long sessionId) {
        return Result.success(service.detail(user(id), sessionId));
    }
    @PostMapping("/{sessionId}/answers")
    public Result<?> answer(@RequestAttribute(value="userId", required=false) Long id, @PathVariable("sessionId") Long sessionId,
                            @RequestBody InterviewService.Answer input) {
        return Result.success(service.answer(user(id), sessionId, input));
    }

    @PostMapping("/{sessionId}/hint")
    public Result<?> hint(@RequestAttribute(value="userId", required=false) Long id,
                          @PathVariable("sessionId") Long sessionId,
                          @RequestBody InterviewService.HintRequest input) {
        return Result.success(service.hint(user(id), sessionId, input));
    }
}
