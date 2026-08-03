package com.pointcloud.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class TaskTypeResponse {
    private Long id;
    private String code;
    private String name;
}
