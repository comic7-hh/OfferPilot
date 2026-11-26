package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.pojo.dto.RevisionApplyDTO;
import com.offerpilot.pojo.dto.RevisionGenerateDTO;
import com.offerpilot.pojo.vo.RevisionApplyVO;
import com.offerpilot.server.service.ResumeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/resume-revisions")
public class ResumeRevisionController {

    @Autowired
    private ResumeService resumeService;

    @PostMapping("/generate")
    public Result<String> generateRevisions(
            @RequestBody RevisionGenerateDTO dto,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        String suggestionsJson = resumeService.generateRevisions(dto.getResumeId(), dto.getJobId(), userId);
        return Result.success(suggestionsJson);
    }

    @PostMapping("/apply")
    public Result<RevisionApplyVO> applyRevisions(
            @RequestBody RevisionApplyDTO dto,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        return Result.success(
                resumeService.applyRevisions(dto.getResumeId(), dto.getJobId(), dto.getAppliedJson(), userId)
        );
    }
}
