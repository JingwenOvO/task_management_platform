package com.pointcloud.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pointcloud.domain.UserRole;
import com.pointcloud.dto.DataPackageGroupTaskResponse;
import com.pointcloud.dto.GroupAssignmentRequest;
import com.pointcloud.entity.AnnotationTaskFrameRecord;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.TaskAssignmentLogRecord;
import com.pointcloud.entity.TaskType;
import com.pointcloud.entity.UserAccount;
import com.pointcloud.mapper.AnnotationTaskFrameMapper;
import com.pointcloud.mapper.AnnotationTaskMapper;
import com.pointcloud.mapper.TaskAssignmentLogMapper;
import com.pointcloud.repository.TaskTypeRepository;
import com.pointcloud.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:groupassignment;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=none"
})
class GroupTaskAssignmentIntegrationTest {
    @Autowired private GroupTaskAssignmentService service;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserAccountRepository users;
    @Autowired private TaskTypeRepository taskTypes;
    @Autowired private AnnotationTaskMapper tasks;
    @Autowired private AnnotationTaskFrameMapper taskFrames;
    @Autowired private TaskAssignmentLogMapper logs;
    private Long adminId;
    private Long annotatorId;
    private Long secondAnnotatorId;

    @BeforeEach
    void setUp() {
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE users (id BIGINT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(64) UNIQUE NOT NULL, password_hash VARCHAR(255) NOT NULL, display_name VARCHAR(128) NOT NULL, role VARCHAR(32) NOT NULL, enabled BOOLEAN NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE task_types (id BIGINT AUTO_INCREMENT PRIMARY KEY, code VARCHAR(64) UNIQUE NOT NULL, name VARCHAR(128) NOT NULL, enabled BOOLEAN NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE user_task_qualifications (id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, task_type_id BIGINT NOT NULL, status VARCHAR(32) NOT NULL, qualified_at TIMESTAMP NULL, qualified_by BIGINT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE data_packages (id BIGINT PRIMARY KEY, package_name VARCHAR(255) NOT NULL, original_filename VARCHAR(512), task_type_id BIGINT NOT NULL, status VARCHAR(32) NOT NULL, archive_storage_path VARCHAR(1024), content_storage_path VARCHAR(1024), sha256 VARCHAR(64), size_bytes BIGINT, uploaded_by BIGINT NOT NULL, failure_reason TEXT, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE data_groups (id BIGINT PRIMARY KEY, package_id BIGINT NOT NULL, group_name VARCHAR(128) NOT NULL, storage_path VARCHAR(1024) NOT NULL, human_storage_path VARCHAR(1024) NOT NULL, frame_count INT NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE data_frames (id BIGINT PRIMARY KEY, group_id BIGINT NOT NULL, frame_name VARCHAR(255) NOT NULL, source_filename VARCHAR(512), source_format VARCHAR(32), storage_path VARCHAR(1024) NOT NULL, sha256 VARCHAR(64) NOT NULL, size_bytes BIGINT NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE annotation_tasks (id BIGINT AUTO_INCREMENT PRIMARY KEY, group_id BIGINT NOT NULL UNIQUE, assignee_id BIGINT, status VARCHAR(32) NOT NULL, submitted_frame_count INT NOT NULL DEFAULT 0, completed_frame_count INT NOT NULL DEFAULT 0, assigned_at TIMESTAMP, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE annotation_task_frames (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT NOT NULL, frame_id BIGINT NOT NULL, ordinal INT NOT NULL, status VARCHAR(32) NOT NULL, current_submission_frame_id BIGINT, submitted_at TIMESTAMP, completed_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE task_assignment_logs (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT NOT NULL, assignee_id BIGINT NOT NULL, operator_id BIGINT NOT NULL, created_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE task_submissions (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT NOT NULL, version INT NOT NULL, submitted_by BIGINT NOT NULL, status VARCHAR(32) NOT NULL, archive_storage_path VARCHAR(1024) NOT NULL, archive_sha256 VARCHAR(64), archive_size_bytes BIGINT, manifest_json TEXT, submitted_at TIMESTAMP NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbc.execute("CREATE TABLE task_reviews (id BIGINT AUTO_INCREMENT PRIMARY KEY, submission_id BIGINT NOT NULL, reviewer_id BIGINT NOT NULL, decision VARCHAR(32) NOT NULL, comment VARCHAR(2000), reviewed_at TIMESTAMP NOT NULL)");
        LocalDateTime now = LocalDateTime.now();
        adminId = user("admin", UserRole.ADMIN).getId();
        annotatorId = user("annotator", UserRole.ANNOTATOR).getId();
        secondAnnotatorId = user("annotator2", UserRole.ANNOTATOR).getId();
        TaskType type = new TaskType(); type.setCode("POINT_CLOUD_POSE"); type.setName("Pose"); type.setEnabled(true); type.setCreatedAt(now); type.setUpdatedAt(now); taskTypes.save(type);
        jdbc.update("INSERT INTO user_task_qualifications (user_id, task_type_id, status, created_at, updated_at) VALUES (?, ?, 'QUALIFIED', ?, ?)", annotatorId, type.getId(), now, now);
        jdbc.update("INSERT INTO user_task_qualifications (user_id, task_type_id, status, created_at, updated_at) VALUES (?, ?, 'QUALIFIED', ?, ?)", secondAnnotatorId, type.getId(), now, now);
        jdbc.update("INSERT INTO data_packages VALUES (1, 'demo', 'demo.zip', ?, 'READY', NULL, NULL, NULL, NULL, ?, NULL, ?, ?)", type.getId(), adminId, now, now);
        jdbc.update("INSERT INTO data_groups VALUES (1, 1, '0', 'source/1/0', 'source/1/0/human', 2, ?, ?)", now, now);
        jdbc.update("INSERT INTO data_frames VALUES (1, 1, '000001', '000001.obj', 'OBJ', 'source/1/0/human/000001.obj', 'a', 1, ?, ?)", now, now);
        jdbc.update("INSERT INTO data_frames VALUES (2, 1, '000002', '000002.obj', 'OBJ', 'source/1/0/human/000002.obj', 'b', 1, ?, ?)", now, now);
    }

    @Test
    void reassignmentResetsEveryFrameButCompletedTaskIsProtected() {
        DataPackageGroupTaskResponse first = service.assignGroup(adminId, 1L, new GroupAssignmentRequest(annotatorId));
        for (AnnotationTaskFrameRecord frame : taskFrames.selectByTaskId(first.getTaskId())) {
            frame.setStatus("COMPLETED"); frame.setCurrentSubmissionFrameId(9L); frame.setSubmittedAt(LocalDateTime.now()); frame.setCompletedAt(LocalDateTime.now());
            taskFrames.updateById(frame);
        }
        AnnotationTaskRecord task = tasks.selectById(first.getTaskId());
        task.setStatus(com.pointcloud.domain.TaskStatus.REJECTED); tasks.updateById(task);

        service.assignGroup(adminId, 1L, new GroupAssignmentRequest(secondAnnotatorId));

        assertThat(tasks.selectById(first.getTaskId()).getAssigneeId()).isEqualTo(secondAnnotatorId);
        assertThat(tasks.selectById(first.getTaskId()).getStatus().name()).isEqualTo("ASSIGNED");
        assertThat(taskFrames.selectByTaskId(first.getTaskId())).allSatisfy(frame -> {
            assertThat(frame.getStatus()).isEqualTo("NOT_STARTED");
            assertThat(frame.getCurrentSubmissionFrameId()).isNull();
            assertThat(frame.getSubmittedAt()).isNull();
            assertThat(frame.getCompletedAt()).isNull();
        });
        task.setStatus(com.pointcloud.domain.TaskStatus.COMPLETED); tasks.updateById(task);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.assignGroup(adminId, 1L, new GroupAssignmentRequest(annotatorId)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void firstAssignmentCreatesOneTaskFramesAndAssignmentLog() {
        DataPackageGroupTaskResponse result = service.assignGroup(adminId, 1L, new GroupAssignmentRequest(annotatorId));

        assertThat(result.getStatus().name()).isEqualTo("ASSIGNED");
        assertThat(result.getAssigneeId()).isEqualTo(annotatorId);
        assertThat(tasks.selectCount(new LambdaQueryWrapper<AnnotationTaskRecord>().eq(AnnotationTaskRecord::getGroupId, 1L))).isEqualTo(1);
        assertThat(taskFrames.selectByTaskId(result.getTaskId())).extracting(AnnotationTaskFrameRecord::getStatus).containsOnly("NOT_STARTED");
        assertThat(logs.selectCount(new LambdaQueryWrapper<TaskAssignmentLogRecord>().eq(TaskAssignmentLogRecord::getTaskId, result.getTaskId()))).isEqualTo(1);
    }

    private UserAccount user(String username, UserRole role) {
        UserAccount user = new UserAccount(); user.setUsername(username); user.setDisplayName(username);
        user.setPasswordHash("hash"); user.setRole(role); user.setEnabled(true);
        return users.save(user);
    }
}
