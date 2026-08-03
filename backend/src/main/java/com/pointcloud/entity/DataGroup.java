package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 对应原始数据包内的一级数据组表 data_groups。 */
@Data
@TableName("data_groups")
public class DataGroup {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("package_id")
    private Long packageId;

    @TableField("group_name")
    private String groupName;

    @TableField("storage_path")
    private String storagePath;

    @TableField("human_storage_path")
    private String humanStoragePath;

    @TableField("frame_count")
    private Integer frameCount;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
