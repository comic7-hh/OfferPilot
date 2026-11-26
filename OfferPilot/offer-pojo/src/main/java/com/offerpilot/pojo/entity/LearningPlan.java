package com.offerpilot.pojo.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.*;
import java.util.List;

@Data
@TableName("learning_plan")
public class LearningPlan {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long sessionId;
    private String title;
    private LocalDate startDate;
    private Integer durationDays;
    private LocalDateTime createdAt;
    @TableField(exist = false) private List<LearningTask> tasks;
    @TableField(exist = false) private Integer totalTasks;
    @TableField(exist = false) private Integer completedTasks;
    @TableField(exist = false) private Integer overdueTasks;
    @TableField(exist = false) private String status;
}
