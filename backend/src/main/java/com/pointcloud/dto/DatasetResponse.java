package com.pointcloud.dto;

import com.pointcloud.domain.DatasetStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class DatasetResponse {
    private Long id;
    private String name;
    private String originalFilename;
    private String taskTypeCode;
    private DatasetStatus status;
    private Long sequenceCount;
    private Long frameCount;
    private String failureReason;
    private LocalDateTime createdAt;
}
