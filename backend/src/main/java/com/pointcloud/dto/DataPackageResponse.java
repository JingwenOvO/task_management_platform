package com.pointcloud.dto;

import com.pointcloud.domain.DatasetStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class DataPackageResponse {
    private Long id;
    private String packageName;
    private String originalFilename;
    private String taskTypeCode;
    private DatasetStatus status;
    private Long groupCount;
    private Long frameCount;
    private Long submittedFrameCount;
    private Long completedFrameCount;
    private String archiveStoragePath;
    private String contentStoragePath;
    private String failureReason;
    private LocalDateTime createdAt;
}
