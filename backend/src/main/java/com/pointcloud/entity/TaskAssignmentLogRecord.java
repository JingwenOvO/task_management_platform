package com.pointcloud.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_assignment_logs")
public class TaskAssignmentLogRecord {
    @TableId(type = IdType.AUTO) private Long id;
    @TableField("task_id") private Long taskId;
    @TableField("assignee_id") private Long assigneeId;
    @TableField("operator_id") private Long operatorId;
    @TableField("created_at") private LocalDateTime createdAt;
}
