package com.offerpilot.server.service.impl;

import com.offerpilot.pojo.entity.JobInfo;
import com.offerpilot.pojo.entity.Resume;
import com.offerpilot.pojo.entity.ResumeVersion;
import com.offerpilot.pojo.vo.RevisionApplyVO;
import com.offerpilot.server.mapper.JobInfoMapper;
import com.offerpilot.server.mapper.ResumeMapper;
import com.offerpilot.server.mapper.ResumeVersionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ResumeServiceImplTest {

    @Mock
    private ResumeMapper resumeMapper;
    @Mock
    private ResumeVersionMapper resumeVersionMapper;
    @Mock
    private JobInfoMapper jobInfoMapper;

    private ResumeServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ResumeServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", resumeMapper);
        ReflectionTestUtils.setField(service, "resumeVersionMapper", resumeVersionMapper);
        ReflectionTestUtils.setField(service, "jobInfoMapper", jobInfoMapper);
    }

    @Test
    void manualEditAppendsVersionToOriginalResume() {
        Resume original = resume(10L, 1L, "原版简历");
        ResumeVersion latest = new ResumeVersion();
        latest.setVersionNum(3);
        when(resumeMapper.selectById(10L)).thenReturn(original);
        when(resumeVersionMapper.selectOne(any())).thenReturn(latest);

        RevisionApplyVO result = service.applyRevisions(10L, null, "{\"姓名\":\"张三\"}", 1L);

        assertEquals("VERSION", result.getMode());
        assertEquals(10L, result.getResumeId());
        assertEquals(4, result.getVersionNum());
        verify(resumeMapper, never()).insert(any());
        verify(resumeVersionMapper).insert(argThat(version ->
                version.getResumeId().equals(10L)
                        && version.getVersionNum().equals(4)
                        && version.getParsedContent().contains("张三")
        ));
    }

    @Test
    void aiOptimizationCreatesIndependentResumeBranch() {
        Resume original = resume(10L, 1L, "原版简历");
        original.setOriginalFilePath("/app/uploads/resumes/original.pdf");
        JobInfo job = new JobInfo();
        job.setId(20L);
        job.setUserId(1L);
        job.setJobName("Java开发工程师");
        when(resumeMapper.selectById(10L)).thenReturn(original);
        when(jobInfoMapper.selectById(20L)).thenReturn(job);
        when(resumeMapper.insert(any())).thenAnswer(invocation -> {
            Resume inserted = invocation.getArgument(0);
            inserted.setId(99L);
            return 1;
        });

        RevisionApplyVO result = service.applyRevisions(
                10L, 20L, "{\"姓名\":\"张三\",\"技能栈\":[\"Java\"]}", 1L
        );

        assertEquals("BRANCH", result.getMode());
        assertEquals(99L, result.getResumeId());
        assertEquals("原版简历 (针对: Java开发工程师)", result.getTitle());
        assertEquals(1, result.getVersionNum());
        verify(resumeMapper).insert(argThat(branch ->
                branch.getId().equals(99L)
                        && branch.getUserId().equals(1L)
                        && branch.getTitle().equals("原版简历 (针对: Java开发工程师)")
                        && branch.getOriginalFilePath().equals(original.getOriginalFilePath())
        ));
        verify(resumeVersionMapper).insert(argThat(version ->
                version.getResumeId().equals(99L)
                        && version.getVersionNum().equals(1)
                        && version.getParsedContent().contains("Java")
        ));
    }

    @Test
    void deleteOwnedResumeRejectsForeignUser() {
        Resume foreign = resume(10L, 2L, "他人简历");
        when(resumeMapper.selectById(10L)).thenReturn(foreign);

        assertThrows(com.offerpilot.common.exception.BaseException.class,
                () -> service.deleteOwnedResume(10L, 1L));
        verify(resumeMapper, never()).deleteById(anyLong());
        verify(resumeVersionMapper, never()).delete(any());
    }

    @Test
    void rollbackResumeVersionAppendsRestoredSnapshotAsLatest() {
        Resume owned = resume(10L, 1L, "我的简历");
        ResumeVersion v1 = new ResumeVersion();
        v1.setVersionNum(1);
        v1.setParsedContent("{\"姓名\":\"初始版本\"}");
        ResumeVersion latest = new ResumeVersion();
        latest.setVersionNum(3);
        latest.setParsedContent("{\"姓名\":\"误改版本\"}");

        when(resumeMapper.selectById(10L)).thenReturn(owned);
        when(resumeVersionMapper.selectOne(any())).thenReturn(v1, latest);

        var res = service.rollbackResumeVersion(10L, 1, 1L);
        assertEquals(4, res.get("versionNum"));
        assertEquals(1, res.get("restoredFrom"));
        verify(resumeVersionMapper).insert(argThat(v ->
                v.getVersionNum().equals(4) && v.getParsedContent().contains("初始版本")
        ));
    }

    @Test
    void jwtUtilsRejectsExpiredTokensAndPreservesTokenType() {
        String secret = "offerpilot_secret_key_needs_to_be_long_enough_for_hs512_algorithm";
        String validRefresh = com.offerpilot.common.utils.JwtUtils.createToken("u@test.com", 5L, "USER", "REFRESH", secret, 60000);
        var claims = com.offerpilot.common.utils.JwtUtils.parseToken(validRefresh, secret);
        assertNotNull(claims);
        assertEquals("REFRESH", claims.get("tokenType"));

        String expired = com.offerpilot.common.utils.JwtUtils.createToken("u@test.com", 5L, "USER", "ACCESS", secret, -5000);
        assertNull(com.offerpilot.common.utils.JwtUtils.parseToken(expired, secret));
    }

    private Resume resume(Long id, Long userId, String title) {
        Resume resume = new Resume();
        resume.setId(id);
        resume.setUserId(userId);
        resume.setTitle(title);
        return resume;
    }
}
