package com.offerpilot.server.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.offerpilot.pojo.entity.LearningTask;
import org.apache.ibatis.annotations.*;
@Mapper
public interface LearningTaskMapper extends BaseMapper<LearningTask> {
    // Set desired state, rather than toggling, so retries are safe.
    @Update("UPDATE learning_task SET completed=#{done}, completed_at=" +
            "CASE WHEN #{done}=TRUE THEN COALESCE(completed_at, NOW()) ELSE NULL END " +
            "WHERE id=#{taskId} AND plan_id=#{planId}")
    int setCompleted(@Param("planId") Long planId, @Param("taskId") Long taskId, @Param("done") boolean done);
}
