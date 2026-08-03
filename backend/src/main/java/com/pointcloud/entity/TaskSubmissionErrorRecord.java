package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_submission_errors")
public class TaskSubmissionErrorRecord {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("submission_id") private Long submissionId;
    @TableField("source_name") private String sourceName;
    @TableField("error_code") private String errorCode;
    @TableField("error_message") private String errorMessage;
    @TableField("created_at") private LocalDateTime createdAt;
}
