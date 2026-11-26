package com.offerpilot.server.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.offerpilot.pojo.entity.Resume;
import com.offerpilot.pojo.vo.RevisionApplyVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface ResumeService extends IService<Resume> {

    String uploadAndParse(MultipartFile file, Long userId);

    String generateRevisions(Long resumeId, Long jobId, Long userId);

    RevisionApplyVO applyRevisions(Long resumeId, Long jobId, String appliedJson, Long userId);

    List<Map<String, Object>> listResumes(Long userId);

    List<Map<String, Object>> listResumeVersions(Long resumeId, Long userId);

    Map<String, Object> rollbackResumeVersion(Long resumeId, Integer targetVersionNum, Long userId);

    void deleteOwnedResume(Long resumeId, Long userId);
}
