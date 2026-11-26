package com.offerpilot.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("interview_question_bank")
public class InterviewQuestionBank {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long sessionId;
    private Integer questionIndex;
    private String jobName;
    private String category;
    private Boolean isFollowUp;
    private Integer sourceScore;
    private String question;
    private String userAnswer;
    private String improvements;
    private String sampleAnswer;
    private String userNote;
    private Boolean mastered;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
