package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pointcloud.domain.SubmissionStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_reviews")
public class TaskReviewRecord {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("submission_id") private Long submissionId;
    @TableField("reviewer_id") private Long reviewerId;
    private SubmissionStatus decision;
    private String comment;
    @TableField("reviewed_at") private LocalDateTime reviewedAt;
}
