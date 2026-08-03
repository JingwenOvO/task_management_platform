package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.entity.DataFrameRecord;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface DataFrameMapper extends BaseMapper<DataFrameRecord> {

    @Select("SELECT * FROM data_frames WHERE group_id = #{groupId} ORDER BY frame_name ASC")
    List<DataFrameRecord> selectByGroupIdOrderByFrameName(@Param("groupId") Long groupId);

    @Select("SELECT COUNT(*) FROM data_frames f INNER JOIN data_groups g ON f.group_id = g.id WHERE g.package_id = #{packageId}")
    long countByPackageId(@Param("packageId") Long packageId);
}
