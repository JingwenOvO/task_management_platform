package com.pointcloud.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DataGroupResponse {
    private Long id;
    private String groupName;
    private String storagePath;
    private String humanStoragePath;
    private Integer frameCount;
}
