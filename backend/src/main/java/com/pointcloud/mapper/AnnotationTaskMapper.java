package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.entity.AnnotationTaskRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface AnnotationTaskMapper extends BaseMapper<AnnotationTaskRecord> {
    @Select("SELECT t.* FROM annotation_tasks t INNER JOIN data_groups g ON t.group_id = g.id WHERE g.package_id = #{packageId} ORDER BY g.group_name ASC")
    List<AnnotationTaskRecord> selectByPackageId(@Param("packageId") Long packageId);

    @Select("SELECT t.* FROM annotation_tasks t WHERE t.assignee_id = #{assigneeId} ORDER BY t.updated_at DESC")
    List<AnnotationTaskRecord> selectByAssigneeId(@Param("assigneeId") Long assigneeId);

    @Select("SELECT * FROM annotation_tasks WHERE group_id = #{groupId}")
    AnnotationTaskRecord selectByGroupId(@Param("groupId") Long groupId);
}
