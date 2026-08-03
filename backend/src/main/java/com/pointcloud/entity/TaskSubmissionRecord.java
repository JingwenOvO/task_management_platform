package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pointcloud.domain.SubmissionStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_submissions")
public class TaskSubmissionRecord {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("task_id") private Long taskId;
    private Integer version;
    @TableField("submitted_by") private Long submittedBy;
    private SubmissionStatus status;
    @TableField("archive_storage_path") private String archiveStoragePath;
    @TableField("archive_sha256") private String archiveSha256;
    @TableField("archive_size_bytes") private Long archiveSizeBytes;
    @TableField("manifest_json") private String manifestJson;
    @TableField("submitted_at") private LocalDateTime submittedAt;
    @TableField("created_at") private LocalDateTime createdAt;
    @TableField("updated_at") private LocalDateTime updatedAt;
}
