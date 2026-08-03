package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pointcloud.domain.SubmissionStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_submission_frames")
public class TaskSubmissionFrameRecord {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("submission_id") private Long submissionId;
    @TableField("task_frame_id") private Long taskFrameId;
    @TableField("review_status") private SubmissionStatus reviewStatus;
    @TableField("reviewed_by") private Long reviewedBy;
    @TableField("reviewed_at") private LocalDateTime reviewedAt;
    @TableField("review_comment") private String reviewComment;
    @TableField("created_at") private LocalDateTime createdAt;
    @TableField("updated_at") private LocalDateTime updatedAt;
}
