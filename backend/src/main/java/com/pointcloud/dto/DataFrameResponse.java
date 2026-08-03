package com.pointcloud.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DataFrameResponse {
    private Long id;
    private String frameKey;
    private String sourceFilename;
    private String sourceFormat;
    private Long sizeBytes;
    private String sourceSha256;
}
