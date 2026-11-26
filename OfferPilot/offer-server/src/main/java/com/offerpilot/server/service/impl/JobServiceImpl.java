package com.offerpilot.server.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.common.utils.AiProxyUtil;
import com.offerpilot.common.utils.FileParseUtil;
import com.offerpilot.common.utils.JobUrlFetchUtil;
import com.offerpilot.pojo.dto.JobParseDTO;
import com.offerpilot.pojo.entity.JobInfo;
import com.offerpilot.server.mapper.JobInfoMapper;
import com.offerpilot.server.service.JobService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class JobServiceImpl extends ServiceImpl<JobInfoMapper, JobInfo> implements JobService {

    @Autowired
    private AiProxyUtil aiProxyUtil;

    @Autowired
    private com.offerpilot.server.service.PromptConfigService promptConfigService;

    @org.springframework.beans.factory.annotation.Value("${app.upload.jobs:./uploads/jobs/}")
    private String uploadDirPath;

    private static final java.util.Set<String> VALID_STAGES = java.util.Set.of(
            "PENDING", "APPLIED", "WRITTEN_TEST", "INTERVIEWING", "OFFER", "REJECTED"
    );

    @Override
    public String parseJob(JobParseDTO dto, org.springframework.web.multipart.MultipartFile file, Long userId) {
        String rawContent = dto.getJdText();
        String sourceUrl = null;

        // 1. 若用户显式传入了 jobUrl，或在 jdText 中直接粘贴了岗位链接，则执行双通道网页正文抓取
        if (StrUtil.isNotBlank(dto.getJobUrl())) {
            sourceUrl = JobUrlFetchUtil.extractFirstHttpUrl(dto.getJobUrl());
            rawContent = JobUrlFetchUtil.fetchJobPageContent(dto.getJobUrl());
        } else if ((file == null || file.isEmpty()) && JobUrlFetchUtil.looksLikeUrlInput(rawContent)) {
            sourceUrl = JobUrlFetchUtil.extractFirstHttpUrl(rawContent);
            rawContent = JobUrlFetchUtil.fetchJobPageContent(rawContent);
        }

        if (file != null && !file.isEmpty()) {
            try {
                File uploadDir = new File(uploadDirPath);
                if (!uploadDir.exists()) uploadDir.mkdirs();
                File destFile = new File(uploadDir, IdUtil.fastSimpleUUID() + ".png");
                file.transferTo(destFile);
                String ocrText = FileParseUtil.extractTextFromImage(destFile);
                rawContent = StrUtil.isBlank(rawContent) ? ocrText : rawContent + "\n" + ocrText;
            } catch (Exception e) {
                throw new BaseException("图片 JD OCR 识别失败: " + e.getMessage());
            }
        }

        if (StrUtil.isBlank(rawContent)) {
            throw new BaseException("岗位 JD 内容不能为空");
        }

        try {
            String template = promptConfigService.getJobParsePrompt();
            String prompt = template.replace("{rawContent}", rawContent);
            String res = aiProxyUtil.generateContent(prompt);
            String extracted = extractJsonFromAiResponse(res);
            try {
                cn.hutool.json.JSONObject obj = cn.hutool.json.JSONUtil.parseObj(extracted);
                obj.set("_rawContent", rawContent);
                if (StrUtil.isNotBlank(sourceUrl)) {
                    obj.set("岗位链接", sourceUrl);
                }
                return obj.toString();
            } catch (Exception ignored) {
                return extracted;
            }
        } catch (BaseException be) {
            throw be;
        } catch (Exception e) {
            throw new BaseException("大模型解析 JD 失败: " + e.getMessage());
        }
    }

    @Override
    public JobInfo saveJob(JobInfo jobInfo) {
        if (jobInfo.getId() != null) {
            JobInfo existing = this.getById(jobInfo.getId());
            if (existing == null || !java.util.Objects.equals(existing.getUserId(), jobInfo.getUserId())) {
                throw new BaseException("目标岗位不存在或无权修改");
            }
            if (StrUtil.isBlank(jobInfo.getApplicationStatus())) {
                jobInfo.setApplicationStatus(StrUtil.blankToDefault(existing.getApplicationStatus(), "PENDING"));
            }
            if (StrUtil.isBlank(jobInfo.getRawContent())) {
                jobInfo.setRawContent(existing.getRawContent());
            }
        } else if (StrUtil.isBlank(jobInfo.getApplicationStatus())) {
            jobInfo.setApplicationStatus("PENDING");
        }
        this.saveOrUpdate(jobInfo);
        return jobInfo;
    }

    @Override
    public JobInfo updateApplicationStatus(Long jobId, String status, Long userId) {
        if (jobId == null || userId == null || StrUtil.isBlank(status)) {
            throw new BaseException("参数不能为空");
        }
        String normalized = status.trim().toUpperCase();
        if (!VALID_STAGES.contains(normalized)) {
            throw new BaseException("无效的投递阶段状态");
        }
        JobInfo existing = this.getById(jobId);
        if (existing == null || !java.util.Objects.equals(existing.getUserId(), userId)) {
            throw new BaseException("目标岗位不存在或无权操作");
        }
        existing.setApplicationStatus(normalized);
        this.updateById(existing);
        return existing;
    }

    @Override
    public void deleteOwnedJob(Long jobId, Long userId) {
        if (jobId == null || userId == null) {
            throw new BaseException("岗位或用户信息不能为空");
        }
        JobInfo existing = this.getById(jobId);
        if (existing == null || !java.util.Objects.equals(existing.getUserId(), userId)) {
            throw new BaseException("目标岗位不存在或无权删除");
        }
        this.removeById(jobId);
    }

    private String extractJsonFromAiResponse(String res) {
        if (StrUtil.isBlank(res)) return "{}";
        Matcher matcher = Pattern.compile("```(?:json)?\\s*([\\s\\S]*?)\\s*```").matcher(res);
        if (matcher.find()) return matcher.group(1).trim();
        int start = res.indexOf("{");
        int end = res.lastIndexOf("}");
        if (start != -1 && end != -1 && start <= end) {
            return res.substring(start, end + 1);
        }
        return res;
    }
}
