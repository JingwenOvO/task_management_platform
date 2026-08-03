package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pointcloud.domain.DatasetStatus;
import lombok.Data;

import java.time.LocalDateTime;

/** 对应只读原始数据包表 data_packages。 */
@Data
@TableName("data_packages")
public class DataPackage {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("package_name")
    private String packageName;

    @TableField("original_filename")
    private String originalFilename;

    @TableField("task_type_id")
    private Long taskTypeId;

    private DatasetStatus status;

    @TableField("archive_storage_path")
    private String archiveStoragePath;

    @TableField("content_storage_path")
    private String contentStoragePath;

    private String sha256;

    @TableField("size_bytes")
    private Long sizeBytes;

    @TableField("uploaded_by")
    private Long uploadedBy;

    @TableField("failure_reason")
    private String failureReason;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
