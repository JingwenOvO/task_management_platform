package com.pointcloud.dto;

import com.pointcloud.domain.QualificationStatus;
import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
public class QualificationUpdateRequest {
    @NotNull(message = "培训状态不能为空")
    private QualificationStatus status;
}
