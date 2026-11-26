package com.offerpilot.server.service;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.pojo.entity.InterviewSession;
import com.offerpilot.server.mapper.InterviewSessionMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@ExtendWith(MockitoExtension.class)
class InterviewReportServiceTest {
    @Mock InterviewSessionMapper sessions;
    @Mock InterviewService interviews;
    ObjectMapper json = new ObjectMapper();
    InterviewReportService service;
    @BeforeEach void setup() { service = new InterviewReportService(sessions, interviews, json); }
    ObjectNode fixture() {
        ObjectNode report = json.createObjectNode().put("status", "COMPLETED").put("questionCount", 4);
        ArrayNode qs = report.putArray("questions");
        for (int i=0; i<4; i++) {
            ObjectNode q = qs.addObject().put("index", i).put("category", i<2 ? "技术" : "项目");
            q.putObject("feedback").put("score", List.of(0, 100, 60, 81).get(i));
        }
        return report;
    }
    @Test void categoryAveragesIncludeZeroAndFocusIsSorted() {
        when(interviews.detail(1L, 10L)).thenReturn(fixture());
        JsonNode r=service.detail(1L,10L);
        assertEquals(50, r.path("categories").get(0).path("score").asInt());
        assertEquals(71, r.path("categories").get(1).path("score").asInt());
        assertEquals("[0,2,3]", r.path("focusQuestions").toString());
    }
    @Test void incompleteInterviewCannotBeAReport() {
        when(interviews.detail(1L,10L)).thenReturn(fixture().put("status","IN_PROGRESS"));
        assertThrows(BaseException.class, () -> service.detail(1L,10L));
    }
    @Test void ownershipRejectionIsPropagated() {
        when(interviews.detail(2L,10L)).thenThrow(new BaseException("无权访问"));
        assertThrows(BaseException.class, () -> service.detail(2L,10L));
    }
    @Test void invalidScoresAreNotSilentlyTreatedAsZero() {
        ObjectNode report=fixture(); ((ObjectNode)report.path("questions").get(0).path("feedback")).remove("score");
        when(interviews.detail(1L,10L)).thenReturn(report);
        assertThrows(BaseException.class, () -> service.detail(1L,10L));
    }
    @Test void summariesCalculateMeanAndExcludePrivatePayload() {
        InterviewSession s=new InterviewSession(); s.setId(10L); s.setJobName("Java"); s.setResumeTitle("简历");
        s.setQuestionCount(4); s.setCreatedAt(LocalDateTime.now()); s.setPayload(fixture().toString());
        when(sessions.selectList(any())).thenReturn(List.of(s));
        JsonNode r=service.list(1L).get(0);
        assertEquals(60,r.path("averageScore").asInt()); assertFalse(r.has("questions")); assertFalse(r.has("payload"));
    }

    @Test void detailExposesRubricsFromStoredSessionPayload() {
        when(interviews.detail(1L, 10L)).thenReturn(fixture());
        InterviewSession raw = new InterviewSession();
        raw.setId(10L);
        raw.setPayload("{\"questions\":[{\"rubric\":\"考察要点1\"},{\"rubric\":\"考察要点2\"},{\"rubric\":\"考察要点3\"},{\"rubric\":\"考察要点4\"}]}");
        when(sessions.selectById(10L)).thenReturn(raw);

        JsonNode r = service.detail(1L, 10L);
        assertEquals("考察要点1", r.path("questions").get(0).path("rubric").asText());
    }
}
