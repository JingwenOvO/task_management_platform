package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 对应 human 目录中一帧只读 OBJ 点云的 data_frames 记录。 */
@Data
@TableName("data_frames")
public class DataFrameRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("group_id")
    private Long groupId;

    @TableField("frame_name")
    private String frameName;

    @TableField("source_filename")
    private String sourceFilename;

    @TableField("source_format")
    private String sourceFormat;

    @TableField("storage_path")
    private String storagePath;

    private String sha256;

    @TableField("size_bytes")
    private Long sizeBytes;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
