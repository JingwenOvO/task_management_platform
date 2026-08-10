package com.pointcloud.dto;

import lombok.Data;

@Data
public class DataPackageProgressRow {
    private Long packageId;
    private Long groupCount;
    private Long frameCount;
    private Long submittedFrameCount;
    private Long completedFrameCount;
}
