package com.pointcloud.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DataPackageFrameResponse {
    private Long id;
    private String frameName;
    private String sourceFilename;
    private String sourceFormat;
    private String storagePath;
    private Long sizeBytes;
    private String sha256;
}
