package com.offerpilot.pojo.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("interview_session")
public class InterviewSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String requestId;
    private Long resumeId;
    private Long jobId;
    private String resumeTitle;
    private String jobName;
    private String difficulty;
    private String status;
    private Integer questionCount;
    private Integer answeredCount;
    private Integer revision;
    private String payload;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
