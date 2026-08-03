package com.pointcloud.dto;

import com.pointcloud.domain.DatasetStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DataPackageUploadProgressResponse {
    private Long packageId;
    private DatasetStatus status;
    private String stage;
    private long processedFrames;
    private long totalFrames;
    private int progressPercent;
    private String failureReason;
}
