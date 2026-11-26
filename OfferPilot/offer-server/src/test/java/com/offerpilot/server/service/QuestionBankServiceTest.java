package com.offerpilot.server.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.pojo.entity.InterviewQuestionBank;
import com.offerpilot.pojo.entity.InterviewSession;
import com.offerpilot.server.mapper.InterviewQuestionBankMapper;
import com.offerpilot.server.mapper.InterviewSessionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuestionBankServiceTest {
    @Mock
    InterviewQuestionBankMapper bankMapper;
    @Mock
    InterviewSessionMapper sessionMapper;

    QuestionBankService service;
    final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new QuestionBankService(bankMapper, sessionMapper, json);
    }

    private InterviewSession completedSession() {
        InterviewSession s = new InterviewSession();
        s.setId(50L);
        s.setUserId(1L);
        s.setJobName("后端研发工程师");
        s.setStatus("COMPLETED");
        s.setPayload("{\"questions\":[" +
                "{\"question\":\"Redis持久化机制对比\",\"category\":\"缓存\",\"answer\":\"RDB和AOF\",\"feedback\":{\"score\":68,\"strengths\":\"点到概念\",\"improvements\":\"补充AOF重写\",\"sampleAnswer\":\"RDB快照与AOF日志结合\"}}," +
                "{\"question\":\"介绍你负责的订单系统\",\"category\":\"项目\",\"answer\":\"详细STAR\",\"feedback\":{\"score\":88,\"strengths\":\"量化充分\",\"improvements\":\"可谈容灾\",\"sampleAnswer\":\"标准STAR\"}}" +
                "]}");
        s.setCreatedAt(LocalDateTime.now());
        return s;
    }

    @Test
    void collectSingleAndWeakSessionQuestionsRespectOwnership() {
        InterviewSession s = completedSession();
        when(sessionMapper.selectById(50L)).thenReturn(s);
        when(bankMapper.selectOne(any())).thenReturn(null);
        doAnswer(inv -> {
            InterviewQuestionBank entity = inv.getArgument(0);
            entity.setId(101L);
            return 1;
        }).when(bankMapper).insert(any());

        // 越权用户禁止收藏他人面试题
        assertThrows(BaseException.class, () -> service.collectSingle(2L, new QuestionBankService.CollectSingle(50L, 0)));

        JsonNode summary = service.collectWeakFromSession(1L, new QuestionBankService.CollectSession(50L, 80));
        assertEquals(1, summary.path("addedCount").asInt());
        assertEquals(1, summary.path("totalSelected").asInt());
        verify(bankMapper, times(1)).insert(any());
    }

    @Test
    void updateNoteAndMasteredStatus() {
        InterviewQuestionBank existing = new InterviewQuestionBank();
        existing.setId(101L);
        existing.setUserId(1L);
        existing.setMastered(false);
        existing.setUserNote("");
        when(bankMapper.selectById(101L)).thenReturn(existing);

        assertThrows(BaseException.class, () -> service.update(2L, 101L, new QuestionBankService.UpdateItem(true, "越权修改")));

        InterviewQuestionBank updated = service.update(1L, 101L, new QuestionBankService.UpdateItem(true, "重点背诵混合持久化配置"));
        assertTrue(updated.getMastered());
        assertEquals("重点背诵混合持久化配置", updated.getUserNote());
        verify(bankMapper).updateById(existing);
    }
}
