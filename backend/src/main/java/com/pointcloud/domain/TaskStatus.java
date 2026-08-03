package com.pointcloud.domain;

/** 标注任务状态，直接映射“待分配、待完成、待审核、已完成”工作流。 */
public enum TaskStatus {
    ASSIGNED,
    PENDING_REVIEW,
    UNDER_REVIEW,
    REJECTED,
    COMPLETED
}
