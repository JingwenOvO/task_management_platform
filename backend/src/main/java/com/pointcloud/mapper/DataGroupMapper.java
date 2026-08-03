package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.entity.DataGroup;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface DataGroupMapper extends BaseMapper<DataGroup> {

    @Select("SELECT * FROM data_groups WHERE package_id = #{packageId} ORDER BY group_name ASC")
    List<DataGroup> selectByPackageIdOrderByGroupName(@Param("packageId") Long packageId);

    @Select("SELECT COUNT(*) FROM data_groups WHERE package_id = #{packageId}")
    long countByPackageId(@Param("packageId") Long packageId);
}
