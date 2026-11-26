package com.offerpilot.pojo.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName(value = "job_info", autoResultMap = true)
public class JobInfo {
    @TableId(type = IdType.AUTO)
    private Long id;
    
    private Long userId;
    private String jobName;
    private String rawContent;
    
    @TableField(typeHandler = JacksonTypeHandler.class)
    private String parsedJd; // 存放结构化JD分析JSON

    private String applicationStatus; // PENDING, APPLIED, WRITTEN_TEST, INTERVIEWING, OFFER, REJECTED
    
    @TableField(fill = FieldFill.INSERT)
    @com.fasterxml.jackson.annotation.JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private LocalDateTime createdAt;
}
