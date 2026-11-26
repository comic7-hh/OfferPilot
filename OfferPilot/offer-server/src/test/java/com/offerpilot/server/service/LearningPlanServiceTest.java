package com.offerpilot.server.service;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.pojo.entity.*;
import com.offerpilot.server.mapper.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@ExtendWith(MockitoExtension.class)
class LearningPlanServiceTest {
    @Mock LearningPlanMapper plans;
    @Mock LearningTaskMapper tasks;
    @Mock LearningPlanWriter writer;
    @Mock InterviewReportService reports;
    LearningPlanService service;
    ObjectMapper json=new ObjectMapper();
    LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
    @BeforeEach void setup() { service=new LearningPlanService(plans,tasks,writer,reports); }
    LearningPlan plan() {
        LearningPlan p=new LearningPlan(); p.setId(20L); p.setUserId(1L); p.setSessionId(10L); return p;
    }
    ObjectNode report() {
        ObjectNode report=json.createObjectNode().put("jobName","Java"); ArrayNode qs=report.putArray("questions");
        for(int i=0;i<3;i++) {
            ObjectNode q=qs.addObject().put("index",i).put("category","技术").put("question","技术问题"+i);
            q.putObject("feedback").put("score",List.of(80,0,60).get(i)).put("improvements","复习事务隔离，做并发实验").put("sampleAnswer","先明确隔离级别");
        }
        return report;
    }
    void detailData() { when(plans.selectById(20L)).thenReturn(plan()); when(tasks.selectList(any())).thenReturn(List.of()); }
    @Test void tasksPrioritizeLowScoresAndStayWithinSchedule() {
        when(reports.detail(1L,10L)).thenReturn(report()); detailData();
        doAnswer(call->{ ((LearningPlan)call.getArgument(0)).setId(20L); return null; }).when(writer).create(any(),anyList());
        service.create(1L,new LearningPlanService.Create(10L,7,today));
        @SuppressWarnings("unchecked") ArgumentCaptor<List<LearningTask>> captured=ArgumentCaptor.forClass(List.class);
        verify(writer).create(any(),captured.capture()); List<LearningTask> items=captured.getValue();
        assertEquals(9,items.size()); assertEquals(1,items.get(0).getQuestionIndex());
        assertEquals(today,items.get(0).getDueDate()); assertEquals(today.plusDays(6),items.get(8).getDueDate());
        assertTrue(items.get(0).getInstructions().contains("并发实验"));
        assertTrue(items.get(3).getTitle().contains("专项练习")); assertTrue(items.get(6).getTitle().contains("表达复测"));
        for(int i=1;i<items.size();i++) assertFalse(items.get(i).getDueDate().isBefore(items.get(i-1).getDueDate()));
    }
    @Test void repeatedCreateKeepsExistingPlanAndProgress() {
        when(plans.selectOne(any())).thenReturn(plan()); detailData();
        assertEquals(20L,service.create(1L,new LearningPlanService.Create(10L,30,today.plusDays(1))).getId());
        verifyNoInteractions(writer,reports);
    }
    @Test void invalidDurationAndPastStartRejected() {
        assertThrows(BaseException.class,()->service.create(1L,new LearningPlanService.Create(10L,5,today)));
        assertThrows(BaseException.class,()->service.create(1L,new LearningPlanService.Create(10L,7,today.minusDays(1))));
        verifyNoInteractions(writer,reports);
    }
    @Test void incompleteOrForeignReportCannotGeneratePlan() {
        when(reports.detail(1L,10L)).thenThrow(new BaseException("不能访问此报告"));
        assertThrows(BaseException.class,()->service.create(1L,new LearningPlanService.Create(10L,7,today)));
        verifyNoInteractions(writer);
    }
    @Test void duplicateCreationRaceReturnsSavedPlan() {
        when(plans.selectOne(any())).thenReturn(null,plan()); when(reports.detail(1L,10L)).thenReturn(report()); detailData();
        doThrow(new DuplicateKeyException("race")).when(writer).create(any(),anyList());
        assertEquals(20L,service.create(1L,new LearningPlanService.Create(10L,14,today)).getId());
    }
    @Test void foreignPlanAndTaskCannotBeChanged() {
        when(plans.selectById(20L)).thenReturn(plan());
        assertThrows(BaseException.class,()->service.completeTask(2L,20L,30L,true));
        LearningTask foreign=new LearningTask();foreign.setPlanId(99L);when(tasks.selectById(30L)).thenReturn(foreign);
        assertThrows(BaseException.class,()->service.completeTask(1L,20L,30L,true));
        verify(tasks,never()).setCompleted(anyLong(),anyLong(),anyBoolean());
    }
    @Test void progressAndOverdueExcludeCompletedItems() {
        when(plans.selectById(20L)).thenReturn(plan());
        List<LearningTask> items=new ArrayList<>();
        for(int i=0;i<3;i++) {LearningTask t=new LearningTask();t.setCompleted(i==0);t.setDueDate(i<2?today.minusDays(1):today);items.add(t);}
        when(tasks.selectList(any())).thenReturn(items);
        LearningPlan p=service.detail(1L,20L);
        assertEquals(1,p.getCompletedTasks());assertEquals(1,p.getOverdueTasks());assertEquals("IN_PROGRESS",p.getStatus());
        items.forEach(t->t.setCompleted(true));assertEquals("COMPLETED",service.detail(1L,20L).getStatus());
    }
    @Test void completionUsesExplicitStateAndSupportsUndo() {
        detailData(); LearningTask t=new LearningTask();t.setPlanId(20L);when(tasks.selectById(30L)).thenReturn(t);
        service.completeTask(1L,20L,30L,true);service.completeTask(1L,20L,30L,true);service.completeTask(1L,20L,30L,false);
        verify(tasks,times(2)).setCompleted(20L,30L,true);verify(tasks).setCompleted(20L,30L,false);
    }
}
