package com.pointcloud.dto;

import com.pointcloud.domain.TaskStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class DataPackageGroupTaskResponse {
    private Long groupId;
    private String groupName;
    private Integer frameCount;
    private Long taskId;
    private TaskStatus status;
    private Long assigneeId;
    private String assigneeName;
    private LocalDateTime createdAt;
    private LocalDateTime assignedAt;
    private Integer submittedFrameCount;
    private Integer completedFrameCount;
    private String lastReviewComment;
}
