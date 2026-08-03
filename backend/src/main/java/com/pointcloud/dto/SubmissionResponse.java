package com.pointcloud.dto;
import com.pointcloud.domain.SubmissionStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import java.time.LocalDateTime;
@Data @AllArgsConstructor
public class SubmissionResponse {
    private Long id; private Long taskId; private Integer version; private SubmissionStatus status; private Integer frameCount; private LocalDateTime submittedAt;
}
