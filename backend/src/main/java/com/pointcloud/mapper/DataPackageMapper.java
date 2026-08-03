package com.pointcloud.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.pointcloud.entity.DataPackage;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface DataPackageMapper extends BaseMapper<DataPackage> {

    @Select("SELECT * FROM data_packages ORDER BY created_at DESC")
    List<DataPackage> selectAllByCreatedAtDesc();
}
