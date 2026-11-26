package com.offerpilot.server.controller;

import com.offerpilot.common.result.Result;
import com.offerpilot.server.service.ResumeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/resumes")
public class ResumeController {

    @Autowired
    private ResumeService resumeService;

    @PostMapping("/upload")
    public Result<String> uploadResume(
            @RequestParam("file") MultipartFile file,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        String parsedJson = resumeService.uploadAndParse(file, userId);
        return Result.success(parsedJson);
    }

    @GetMapping("/list")
    public Result<List<Map<String, Object>>> listResumes(
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        return Result.success(resumeService.listResumes(userId));
    }

    @GetMapping("/{id}/versions")
    public Result<List<Map<String, Object>>> listVersions(
            @PathVariable("id") Long id,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        return Result.success(resumeService.listResumeVersions(id, userId));
    }

    @PostMapping("/{id}/rollback")
    public Result<Map<String, Object>> rollbackVersion(
            @PathVariable("id") Long id,
            @RequestBody Map<String, Object> payload,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        Integer versionNum = payload != null && payload.get("versionNum") != null
                ? Integer.valueOf(String.valueOf(payload.get("versionNum")))
                : null;
        return Result.success(resumeService.rollbackResumeVersion(id, versionNum, userId));
    }

    @PostMapping("/delete")
    public Result<Void> deleteResume(
            @RequestBody Map<String, Object> payload,
            @RequestAttribute(value = "userId", required = false) Long userId
    ) {
        if (userId == null) userId = 1L;
        if (payload.get("id") != null) {
            Long id = Long.valueOf(payload.get("id").toString());
            resumeService.deleteOwnedResume(id, userId);
        }
        return Result.success(null);
    }
}
