package com.pointcloud.service;

import com.pointcloud.domain.SubmissionStatus;
import com.pointcloud.dto.SubmissionResponse;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.TaskSubmissionFrameRecord;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.AnnotationTaskMapper;
import com.pointcloud.mapper.DataFrameMapper;
import com.pointcloud.mapper.TaskSubmissionFrameMapper;
import com.pointcloud.mapper.TaskSubmissionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(properties = {
        "app.storage.root=./target/mybatis-submission-storage",
        "spring.datasource.url=jdbc:h2:mem:mybatissubmission;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=none"
})
class TaskSubmissionServiceIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TaskSubmissionService service;
    @Autowired private AnnotationTaskMapper taskMapper;
    @Autowired private AnnotationTaskFrameMapper taskFrameMapper;
    @Autowired private DataFrameMapper dataFrameMapper;
    @Autowired private TaskSubmissionMapper submissionMapper;
    @Autowired private TaskSubmissionFrameMapper submissionFrameMapper;

    @BeforeEach
    void prepareSchema() {
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE data_packages (id BIGINT AUTO_INCREMENT PRIMARY KEY, package_name VARCHAR(255), original_filename VARCHAR(512), task_type_id BIGINT, status VARCHAR(32), archive_storage_path VARCHAR(1024), content_storage_path VARCHAR(1024), sha256 VARCHAR(64), size_bytes BIGINT, uploaded_by BIGINT, failure_reason VARCHAR(2000), created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE data_groups (id BIGINT AUTO_INCREMENT PRIMARY KEY, package_id BIGINT, group_name VARCHAR(128), storage_path VARCHAR(1024), human_storage_path VARCHAR(1024), frame_count INT, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE data_frames (id BIGINT AUTO_INCREMENT PRIMARY KEY, group_id BIGINT, frame_name VARCHAR(255), source_filename VARCHAR(512), source_format VARCHAR(32), storage_path VARCHAR(1024), sha256 VARCHAR(64), size_bytes BIGINT, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE annotation_tasks (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_code VARCHAR(64), group_id BIGINT, assignee_id BIGINT, status VARCHAR(32), submitted_frame_count INT NOT NULL DEFAULT 0, completed_frame_count INT NOT NULL DEFAULT 0, assigned_at TIMESTAMP, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE annotation_task_frames (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT, frame_id BIGINT, ordinal INT, status VARCHAR(32), current_submission_frame_id BIGINT, submitted_at TIMESTAMP, completed_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE task_submissions (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT, version INT, submitted_by BIGINT, status VARCHAR(32), archive_storage_path VARCHAR(1024), archive_sha256 VARCHAR(64), archive_size_bytes BIGINT, manifest_json TEXT, submitted_at TIMESTAMP, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE task_submission_frames (id BIGINT AUTO_INCREMENT PRIMARY KEY, submission_id BIGINT, task_frame_id BIGINT, review_status VARCHAR(32), reviewed_by BIGINT, reviewed_at TIMESTAMP, review_comment VARCHAR(2000), created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE task_submission_errors (id BIGINT AUTO_INCREMENT PRIMARY KEY, submission_id BIGINT, source_name VARCHAR(1024), error_code VARCHAR(64), error_message VARCHAR(2000), created_at TIMESTAMP)");
        jdbc.update("INSERT INTO data_packages (id, package_name, task_type_id, status, uploaded_by) VALUES (1, 'sample', 1, 'READY', 99)");
        jdbc.update("INSERT INTO data_groups (id, package_id, group_name, storage_path, human_storage_path, frame_count) VALUES (2, 1, '0', 'source/1/0', 'source/1/0/human', 1)");
        jdbc.update("INSERT INTO data_frames (id, group_id, frame_name, source_filename, source_format, storage_path, sha256, size_bytes) VALUES (3, 2, '000001', '000001.obj', 'OBJ', 'source/1/0/human/000001.obj', 'a', 1)");
        jdbc.update("INSERT INTO annotation_tasks (id, task_code, group_id, assignee_id, status) VALUES (4, 'PCAT-P1-G2', 2, 42, 'ASSIGNED')");
        jdbc.update("INSERT INTO annotation_task_frames (id, task_id, frame_id, ordinal, status) VALUES (5, 4, 3, 1, 'NOT_STARTED')");
    }

    @Test
    void acceptsOneValidFrameAsAPartialSubmissionAndUpdatesOnlyThatFrame() throws Exception {
        assertEquals("000001", dataFrameMapper.selectById(3L).getFrameName());
        assertEquals(1, taskFrameMapper.selectByTaskId(4L).size());
        SubmissionResponse response = service.submit(42L, 4L,
                new MockMultipartFile("file", "result.zip", "application/zip", resultZip()));

        assertEquals(1, response.getFrameCount());
        assertEquals(SubmissionStatus.PENDING_REVIEW, response.getStatus());
        assertEquals(1, submissionMapper.selectCount(null));
        AnnotationTaskRecord task = taskMapper.selectById(4L);
        assertEquals("PENDING_REVIEW", task.getStatus().name());
        AnnotationTaskFrameRecord taskFrame = taskFrameMapper.selectById(5L);
        assertEquals("PENDING_REVIEW", taskFrame.getStatus());
        assertNotNull(taskFrame.getCurrentSubmissionFrameId());
        TaskSubmissionFrameRecord submissionFrame = submissionFrameMapper.selectBySubmissionId(response.getId()).get(0);
        assertEquals(SubmissionStatus.PENDING_REVIEW, submissionFrame.getReviewStatus());
    }

    private byte[] resultZip() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("skele/000001_skeleton.json"));
            zip.write(validJson().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("skele/000001_skeleton.obj"));
            for (int index = 0; index < 15; index++) zip.write(("v " + index + " 0 0\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private String validJson() {
        StringBuilder result = new StringBuilder("{\"joints\":{");
        for (int index = 0; index < 15; index++) {
            if (index > 0) result.append(',');
            result.append('\"').append(index).append("\":[0,0,0]");
        }
        return result.append("}}").toString();
    }
}
