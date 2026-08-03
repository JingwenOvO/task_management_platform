package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("annotation_task_frames")
public class AnnotationTaskFrameRecord {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("task_id") private Long taskId;
    @TableField("frame_id") private Long frameId;
    private Integer ordinal;
    private String status;
    @TableField("current_submission_frame_id") private Long currentSubmissionFrameId;
    @TableField("submitted_at") private LocalDateTime submittedAt;
    @TableField("completed_at") private LocalDateTime completedAt;
}
