package com.pointcloud.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class DatasetGroupResponse {
    private Long id;
    private String groupName;
    private String sourceRelativePath;
    private Integer frameCount;
}
