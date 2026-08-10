package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pointcloud.domain.TaskStatus;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("annotation_tasks")
public class AnnotationTaskRecord {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("group_id") private Long groupId;
    @TableField("assignee_id") private Long assigneeId;
    private TaskStatus status;
    @TableField("submitted_frame_count") private Integer submittedFrameCount;
    @TableField("completed_frame_count") private Integer completedFrameCount;
    @TableField("assigned_at") private LocalDateTime assignedAt;
    @TableField("created_at") private LocalDateTime createdAt;
    @TableField("updated_at") private LocalDateTime updatedAt;
}
