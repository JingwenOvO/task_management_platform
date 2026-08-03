package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.entity.TaskSubmissionFrameRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface TaskSubmissionFrameMapper extends BaseMapper<TaskSubmissionFrameRecord> {
    @Select("SELECT * FROM task_submission_frames WHERE submission_id = #{submissionId} ORDER BY id ASC")
    List<TaskSubmissionFrameRecord> selectBySubmissionId(@Param("submissionId") Long submissionId);

    @Select("SELECT * FROM task_submission_frames WHERE task_frame_id = #{taskFrameId} ORDER BY id DESC LIMIT 1")
    TaskSubmissionFrameRecord selectLatestByTaskFrameId(@Param("taskFrameId") Long taskFrameId);
}
