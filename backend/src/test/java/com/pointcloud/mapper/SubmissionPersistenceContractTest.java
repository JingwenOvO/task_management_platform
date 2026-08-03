package com.pointcloud.mapper;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class SubmissionPersistenceContractTest {

    @Test
    void submissionPersistenceUsesMyBatisPlusMappers() {
        assertDoesNotThrow(() -> Class.forName("com.pointcloud.mapper.TaskSubmissionMapper"));
        assertDoesNotThrow(() -> Class.forName("com.pointcloud.mapper.TaskSubmissionFrameMapper"));
        assertDoesNotThrow(() -> Class.forName("com.pointcloud.mapper.TaskSubmissionErrorMapper"));
        assertDoesNotThrow(() -> Class.forName("com.pointcloud.mapper.TaskReviewMapper"));
    }
}
