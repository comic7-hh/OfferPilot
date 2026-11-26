package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.pojo.dto.JobParseDTO;
import com.offerpilot.server.service.JobService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/jobs")
public class JobController {

    @Autowired
    private JobService jobService;

    @PostMapping("/parse")
    public Result<String> parseJob(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "jdText", required = false) String jdText,
            @RequestParam(value = "jobUrl", required = false) String jobUrl,
            @RequestParam(value = "jobName", required = false) String jobName,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        JobParseDTO dto = new JobParseDTO();
        dto.setJdText(jdText);
        dto.setJobUrl(jobUrl);
        dto.setJobName(jobName);
        String parsedJson = jobService.parseJob(dto, file, userId);
        return Result.success(parsedJson);
    }

    @PostMapping("/add")
    public Result<com.offerpilot.pojo.entity.JobInfo> addJob(
            @RequestBody com.offerpilot.pojo.entity.JobInfo jobInfo,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        jobInfo.setUserId(userId);
        return Result.success(jobService.saveJob(jobInfo));
    }

    @GetMapping("/list")
    public Result<java.util.List<com.offerpilot.pojo.entity.JobInfo>> listJobs(
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        java.util.List<com.offerpilot.pojo.entity.JobInfo> list = jobService.list(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.offerpilot.pojo.entity.JobInfo>()
                        .eq(com.offerpilot.pojo.entity.JobInfo::getUserId, userId)
                        .orderByDesc(com.offerpilot.pojo.entity.JobInfo::getCreatedAt)
        );
        return Result.success(list);
    }

    @PutMapping("/{id}/status")
    public Result<com.offerpilot.pojo.entity.JobInfo> updateStatus(
            @PathVariable("id") Long id,
            @RequestBody java.util.Map<String, Object> payload,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        String status = payload.get("applicationStatus") != null ? String.valueOf(payload.get("applicationStatus")) : "";
        return Result.success(jobService.updateApplicationStatus(id, status, userId));
    }

    @PostMapping("/delete")
    public Result<Void> deleteJob(
            @RequestBody java.util.Map<String, Object> payload,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        if (payload.get("id") != null) {
            Long id = Long.valueOf(payload.get("id").toString());
            jobService.deleteOwnedJob(id, userId);
        }
        return Result.success(null);
    }
}
