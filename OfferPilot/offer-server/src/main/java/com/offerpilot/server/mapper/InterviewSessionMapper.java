package com.offerpilot.server.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.offerpilot.pojo.entity.InterviewSession;
import org.apache.ibatis.annotations.*;

@Mapper
public interface InterviewSessionMapper extends BaseMapper<InterviewSession> {
    // Compare-and-swap prevents concurrent requests from overwriting accepted answers.
    @Update("UPDATE interview_session SET payload=#{s.payload}, question_count=#{s.questionCount}, answered_count=#{s.answeredCount}, " +
            "status=#{s.status}, revision=revision+1, updated_at=#{s.updatedAt} " +
            "WHERE id=#{s.id} AND user_id=#{s.userId} AND revision=#{s.revision}")
    int saveProgress(@Param("s") InterviewSession session);
}
