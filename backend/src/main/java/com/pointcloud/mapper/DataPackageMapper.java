package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.dto.DataPackageProgressRow;
import com.pointcloud.entity.DataPackage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface DataPackageMapper extends BaseMapper<DataPackage> {

    @Select("SELECT * FROM data_packages ORDER BY created_at DESC")
    List<DataPackage> selectAllByCreatedAtDesc();

    @Select("SELECT * FROM data_packages ORDER BY created_at DESC LIMIT #{limit} OFFSET #{offset}")
    List<DataPackage> selectPageByCreatedAtDesc(@Param("offset") long offset, @Param("limit") int limit);

    @Select("<script>" +
            "SELECT g.package_id AS package_id, COUNT(g.id) AS group_count, COALESCE(SUM(g.frame_count), 0) AS frame_count, " +
            "COALESCE(SUM(t.submitted_frame_count), 0) AS submitted_frame_count, " +
            "COALESCE(SUM(t.completed_frame_count), 0) AS completed_frame_count " +
            "FROM data_groups g " +
            "LEFT JOIN annotation_tasks t ON t.group_id = g.id " +
            "WHERE g.package_id IN " +
            "<foreach collection='packageIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> " +
            "GROUP BY g.package_id" +
            "</script>")
    List<DataPackageProgressRow> selectProgressByPackageIds(@Param("packageIds") List<Long> packageIds);
}
