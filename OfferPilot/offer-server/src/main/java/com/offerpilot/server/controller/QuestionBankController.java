package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.server.service.QuestionBankService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/question-bank")
@RequiredArgsConstructor
public class QuestionBankController {
    private final QuestionBankService service;

    private Long user(Long id) {
        return id == null ? 1L : id;
    }

    @GetMapping
    public Result<?> list(@RequestAttribute(value = "userId", required = false) Long id,
                          @RequestParam(value = "mastered", required = false) Boolean mastered,
                          @RequestParam(value = "keyword", required = false) String keyword) {
        return Result.success(service.list(user(id), mastered, keyword));
    }

    @PostMapping("/collect")
    public Result<?> collectSingle(@RequestAttribute(value = "userId", required = false) Long id,
                                   @RequestBody QuestionBankService.CollectSingle input) {
        return Result.success(service.collectSingle(user(id), input));
    }

    @PostMapping("/collect-session")
    public Result<?> collectSession(@RequestAttribute(value = "userId", required = false) Long id,
                                    @RequestBody QuestionBankService.CollectSession input) {
        return Result.success(service.collectWeakFromSession(user(id), input));
    }

    @PatchMapping("/{itemId}")
    public Result<?> update(@RequestAttribute(value = "userId", required = false) Long id,
                            @PathVariable("itemId") Long itemId,
                            @RequestBody QuestionBankService.UpdateItem input) {
        return Result.success(service.update(user(id), itemId, input));
    }

    @DeleteMapping("/{itemId}")
    public Result<?> delete(@RequestAttribute(value = "userId", required = false) Long id,
                            @PathVariable("itemId") Long itemId) {
        service.delete(user(id), itemId);
        return Result.success();
    }
}
