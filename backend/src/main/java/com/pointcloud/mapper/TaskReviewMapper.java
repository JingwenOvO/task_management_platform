package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.entity.TaskReviewRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface TaskReviewMapper extends BaseMapper<TaskReviewRecord> {
    @Select("SELECT r.comment FROM task_reviews r INNER JOIN task_submissions s ON r.submission_id = s.id WHERE s.task_id = #{taskId} ORDER BY r.reviewed_at DESC LIMIT 1")
    String selectLatestCommentByTaskId(@Param("taskId") Long taskId);
}
