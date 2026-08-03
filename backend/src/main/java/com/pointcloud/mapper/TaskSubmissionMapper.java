package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.domain.SubmissionStatus;
import com.pointcloud.entity.TaskSubmissionRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface TaskSubmissionMapper extends BaseMapper<TaskSubmissionRecord> {
    @Select("SELECT COALESCE(MAX(version), 0) FROM task_submissions WHERE task_id = #{taskId}")
    Integer selectMaxVersionByTaskId(@Param("taskId") Long taskId);

    @Select("SELECT * FROM task_submissions WHERE status = #{status} ORDER BY submitted_at ASC")
    List<TaskSubmissionRecord> selectByStatus(@Param("status") SubmissionStatus status);
}
