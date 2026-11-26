package com.offerpilot.pojo.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.*;

@Data
@TableName("learning_task")
public class LearningTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long planId;
    private Integer questionIndex;
    private String category;
    private Integer sourceScore;
    private String title;
    private String instructions;
    private LocalDate dueDate;
    private Integer sortOrder;
    private Boolean completed;
    private LocalDateTime completedAt;
}
