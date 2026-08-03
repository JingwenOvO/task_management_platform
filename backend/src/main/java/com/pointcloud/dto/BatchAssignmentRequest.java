package com.pointcloud.dto;

import lombok.Data;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Size;
import java.util.List;

@Data
public class BatchAssignmentRequest {
    @NotEmpty(message = "请至少选择一个任务")
    private List<Long> taskIds;

    @NotEmpty(message = "请至少选择一名标注员")
    private List<Long> assigneeIds;

    @Size(max = 500, message = "分配备注不能超过 500 个字符")
    private String reason;
}
