package com.offerpilot.pojo.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName(value = "resume_version", autoResultMap = true)
public class ResumeVersion {
    @TableId(type = IdType.AUTO)
    private Long id;
    
    private Long resumeId;
    private Integer versionNum;
    
    @TableField(typeHandler = JacksonTypeHandler.class)
    private String parsedContent; // 存放结构化JSON
    
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
