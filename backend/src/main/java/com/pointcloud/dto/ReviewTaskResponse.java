package com.pointcloud.dto;
import lombok.AllArgsConstructor;
import lombok.Data;
import com.pointcloud.domain.TaskStatus;
import java.time.LocalDateTime;
@Data @AllArgsConstructor
public class ReviewTaskResponse {
    private Long submissionId; private Long taskId; private String taskCode; private String packageName; private String groupName; private String submitterName; private Integer version; private LocalDateTime submittedAt; private TaskStatus status;
}
