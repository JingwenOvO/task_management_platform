package com.pointcloud.domain;

import java.util.EnumSet;
import java.util.Set;

/** 标注人员“我的任务”页面的四个操作分区。 */
public enum MyTaskTab {
    TODO(EnumSet.of(TaskStatus.ASSIGNED, TaskStatus.REJECTED)),
    PENDING_REVIEW(EnumSet.of(TaskStatus.PENDING_REVIEW)),
    UNDER_REVIEW(EnumSet.of(TaskStatus.UNDER_REVIEW)),
    COMPLETED(EnumSet.of(TaskStatus.COMPLETED));

    private final Set<TaskStatus> statuses;

    MyTaskTab(Set<TaskStatus> statuses) {
        this.statuses = statuses;
    }

    public boolean includes(TaskStatus status) {
        return statuses.contains(status);
    }
}
