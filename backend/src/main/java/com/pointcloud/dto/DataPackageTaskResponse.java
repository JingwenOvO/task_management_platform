package com.pointcloud.dto;

import com.pointcloud.domain.TaskStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class DataPackageTaskResponse {
    private Long id;
    private String taskCode;
    private Long packageId;
    private String packageName;
    private Long groupId;
    private String groupName;
    private Integer frameCount;
    private TaskStatus status;
    private Long assigneeId;
    private String assigneeName;
    private LocalDateTime assignedAt;
    private Integer submittedFrameCount;
    private Integer completedFrameCount;
    private String lastReviewComment;
}
