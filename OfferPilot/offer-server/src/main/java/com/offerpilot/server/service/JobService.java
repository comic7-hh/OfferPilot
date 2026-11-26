package com.offerpilot.server.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.offerpilot.pojo.entity.JobInfo;
import com.offerpilot.pojo.dto.JobParseDTO;

public interface JobService extends IService<JobInfo> {
    /**
     * 解析岗位 JD (支持文本或图片 OCR)
     */
    String parseJob(JobParseDTO dto, org.springframework.web.multipart.MultipartFile file, Long userId);
    
    JobInfo saveJob(JobInfo jobInfo);

    JobInfo updateApplicationStatus(Long jobId, String status, Long userId);

    void deleteOwnedJob(Long jobId, Long userId);
}
