package com.pointcloud.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:taskprogress;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=none"
})
class TaskProgressServiceIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TaskProgressService service;

    @BeforeEach
    void prepareSchema() {
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE annotation_tasks (id BIGINT PRIMARY KEY, group_id BIGINT, assignee_id BIGINT, status VARCHAR(32), submitted_frame_count INT NOT NULL DEFAULT 0, completed_frame_count INT NOT NULL DEFAULT 0, assigned_at TIMESTAMP, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE annotation_task_frames (id BIGINT PRIMARY KEY, task_id BIGINT, frame_id BIGINT, ordinal INT, status VARCHAR(32), current_submission_frame_id BIGINT, submitted_at TIMESTAMP, completed_at TIMESTAMP)");
    }

    @Test
    void recalculatesSubmittedAndCompletedCountsFromCurrentFrameStatuses() {
        jdbc.update("INSERT INTO annotation_tasks (id, group_id, status) VALUES (1, 1, 'ASSIGNED')");
        jdbc.update("INSERT INTO annotation_task_frames (id, task_id, frame_id, ordinal, status) VALUES (11, 1, 101, 1, 'NOT_STARTED')");
        jdbc.update("INSERT INTO annotation_task_frames (id, task_id, frame_id, ordinal, status) VALUES (12, 1, 102, 2, 'PENDING_REVIEW')");
        jdbc.update("INSERT INTO annotation_task_frames (id, task_id, frame_id, ordinal, status) VALUES (13, 1, 103, 3, 'COMPLETED')");
        jdbc.update("INSERT INTO annotation_task_frames (id, task_id, frame_id, ordinal, status) VALUES (14, 1, 104, 4, 'REJECTED')");

        service.recalculate(1L);

        assertThat(jdbc.queryForObject("SELECT submitted_frame_count FROM annotation_tasks WHERE id = 1", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT completed_frame_count FROM annotation_tasks WHERE id = 1", Integer.class)).isEqualTo(1);
    }
}
