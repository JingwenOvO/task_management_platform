package com.pointcloud.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MyTaskTabTest {

    @Test
    void groupsRejectedTasksWithTasksStillNeedingWork() {
        assertThat(MyTaskTab.TODO.includes(TaskStatus.ASSIGNED)).isTrue();
        assertThat(MyTaskTab.TODO.includes(TaskStatus.REJECTED)).isTrue();
        assertThat(MyTaskTab.TODO.includes(TaskStatus.PENDING_REVIEW)).isFalse();
    }

    @Test
    void mapsEachRemainingTabToExactlyOneTaskStatus() {
        assertThat(MyTaskTab.PENDING_REVIEW.includes(TaskStatus.PENDING_REVIEW)).isTrue();
        assertThat(MyTaskTab.UNDER_REVIEW.includes(TaskStatus.UNDER_REVIEW)).isTrue();
        assertThat(MyTaskTab.COMPLETED.includes(TaskStatus.COMPLETED)).isTrue();
    }
}
