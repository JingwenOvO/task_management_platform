package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface AnnotationTaskFrameMapper extends BaseMapper<AnnotationTaskFrameRecord> {
    @Select("SELECT * FROM annotation_task_frames WHERE task_id = #{taskId} ORDER BY ordinal ASC")
    List<AnnotationTaskFrameRecord> selectByTaskId(@Param("taskId") Long taskId);
}
