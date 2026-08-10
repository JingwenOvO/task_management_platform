package com.pointcloud.service;

import com.pointcloud.domain.UserRole;
import com.pointcloud.dto.DataGroupResponse;
import com.pointcloud.dto.DataPackageResponse;
import com.pointcloud.entity.TaskType;
import com.pointcloud.entity.UserAccount;
import com.pointcloud.repository.TaskTypeRepository;
import com.pointcloud.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** 验证新的 data_packages / data_groups / data_frames MyBatis 写入链路。 */
@SpringBootTest(properties = {
        "app.storage.root=./target/mybatis-package-storage",
        "spring.datasource.url=jdbc:h2:mem:mybatispackage;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=none"
})
class DataPackageServiceIntegrationTest {

    @Autowired private DataPackageService service;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserAccountRepository userRepository;
    @Autowired private TaskTypeRepository taskTypeRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Value("${app.storage.root}") private String storageRoot;
    private Long adminId;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute("DROP ALL OBJECTS");
        jdbcTemplate.execute("CREATE TABLE users (id BIGINT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(64) NOT NULL UNIQUE, password_hash VARCHAR(255) NOT NULL, display_name VARCHAR(128) NOT NULL, role VARCHAR(32) NOT NULL, enabled BOOLEAN NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE task_types (id BIGINT AUTO_INCREMENT PRIMARY KEY, code VARCHAR(64) NOT NULL UNIQUE, name VARCHAR(128) NOT NULL, enabled BOOLEAN NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE data_packages (id BIGINT AUTO_INCREMENT PRIMARY KEY, package_name VARCHAR(255) NOT NULL UNIQUE, original_filename VARCHAR(512), task_type_id BIGINT NOT NULL, status VARCHAR(32) NOT NULL, archive_storage_path VARCHAR(1024), content_storage_path VARCHAR(1024), sha256 VARCHAR(64), size_bytes BIGINT, uploaded_by BIGINT NOT NULL, failure_reason TEXT, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE data_groups (id BIGINT AUTO_INCREMENT PRIMARY KEY, package_id BIGINT NOT NULL, group_name VARCHAR(128) NOT NULL, storage_path VARCHAR(1024) NOT NULL, human_storage_path VARCHAR(1024) NOT NULL, frame_count INT NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE data_frames (id BIGINT AUTO_INCREMENT PRIMARY KEY, group_id BIGINT NOT NULL, frame_name VARCHAR(255) NOT NULL, source_filename VARCHAR(512), source_format VARCHAR(32), storage_path VARCHAR(1024) NOT NULL, sha256 VARCHAR(64) NOT NULL, size_bytes BIGINT NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE annotation_tasks (id BIGINT AUTO_INCREMENT PRIMARY KEY, group_id BIGINT NOT NULL, assignee_id BIGINT, status VARCHAR(32) NOT NULL, submitted_frame_count INT NOT NULL DEFAULT 0, completed_frame_count INT NOT NULL DEFAULT 0, assigned_at TIMESTAMP, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE annotation_task_frames (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT NOT NULL, frame_id BIGINT NOT NULL, ordinal INT NOT NULL, status VARCHAR(32) NOT NULL, current_submission_frame_id BIGINT, submitted_at TIMESTAMP, completed_at TIMESTAMP)");
        jdbcTemplate.execute("CREATE TABLE task_assignment_logs (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT NOT NULL, assignee_id BIGINT NOT NULL, operator_id BIGINT NOT NULL, created_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE task_submissions (id BIGINT AUTO_INCREMENT PRIMARY KEY, task_id BIGINT NOT NULL, version INT NOT NULL, submitted_by BIGINT NOT NULL, status VARCHAR(32) NOT NULL, archive_storage_path VARCHAR(1024) NOT NULL, archive_sha256 VARCHAR(64) NOT NULL, archive_size_bytes BIGINT NOT NULL, manifest_json TEXT NOT NULL, submitted_at TIMESTAMP NOT NULL, created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE task_submission_frames (id BIGINT AUTO_INCREMENT PRIMARY KEY, submission_id BIGINT NOT NULL, task_frame_id BIGINT NOT NULL, review_status VARCHAR(32) NOT NULL, reviewed_by BIGINT, reviewed_at TIMESTAMP, review_comment VARCHAR(2000), created_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE task_submission_errors (id BIGINT AUTO_INCREMENT PRIMARY KEY, submission_id BIGINT NOT NULL, source_name VARCHAR(1024) NOT NULL, error_code VARCHAR(64) NOT NULL, error_message VARCHAR(2000) NOT NULL, created_at TIMESTAMP NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE task_reviews (id BIGINT AUTO_INCREMENT PRIMARY KEY, submission_id BIGINT NOT NULL, reviewer_id BIGINT NOT NULL, decision VARCHAR(32) NOT NULL, comment VARCHAR(2000), reviewed_at TIMESTAMP NOT NULL)");
        ensureTaskType();
        adminId = userRepository.findByUsername("admin").map(UserAccount::getId).orElseGet(this::createAdmin);
        Path root = Paths.get(storageRoot).toAbsolutePath();
        if (Files.exists(root)) try (java.util.stream.Stream<Path> paths = Files.walk(root)) { paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> { try { Files.deleteIfExists(path); } catch (Exception ignored) { } }); }
    }

    @Test
    void uploadsPackageAndWritesGroupPathsAndFramePaths() throws Exception {
        DataPackageResponse response = service.upload(adminId, zip("lxy.zip",
                "lxy/0/human/000001.obj", "v 0 0 0\n",
                "lxy/8/human/000002.obj", "v 1 1 1\n"));

        assertThat(response.getPackageName()).isEqualTo("lxy");
        assertThat(response.getGroupCount()).isEqualTo(2);
        assertThat(response.getFrameCount()).isEqualTo(2);
        assertThat(response.getArchiveStoragePath()).isEqualTo("source/" + response.getId() + "/original.zip");
        assertThat(service.listGroups(response.getId())).extracting(DataGroupResponse::getGroupName).containsExactly("0", "8");
        assertThat(service.listGroups(response.getId()).get(0).getHumanStoragePath()).isEqualTo("source/" + response.getId() + "/0/human");
        assertThat(service.listFrames(response.getId(), service.listGroups(response.getId()).get(0).getId()).get(0).getStoragePath())
                .isEqualTo("source/" + response.getId() + "/0/human/000001.obj");
    }

    @Test
    void reportsPersistedReadyPackageWhenNoRuntimeProgressExists() throws Exception {
        DataPackageResponse response = service.upload(adminId, zip("progress.zip",
                "progress/0/human/000001.obj", "v 0 0 0\n"));

        assertThat(service.getUploadProgress(response.getId()).getStatus().name()).isEqualTo("READY");
        assertThat(service.getUploadProgress(response.getId()).getProgressPercent()).isEqualTo(100);
    }

    @Test
    void startsUploadThenPublishesFramesInBackground() throws Exception {
        DataPackageResponse started = service.startUpload(adminId, zip("async.zip",
                "async/0/human/000001.obj", "v 0 0 0\n",
                "async/0/human/000002.obj", "v 1 1 1\n"));

        assertThat(started.getStatus().name()).isEqualTo("UPLOADING");
        long deadline = System.currentTimeMillis() + 5000;
        while (!"READY".equals(service.getUploadProgress(started.getId()).getStatus().name())
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(25);
        }
        assertThat(service.getUploadProgress(started.getId()).getStatus().name()).isEqualTo("READY");
        assertThat(service.getPackage(started.getId()).getFrameCount()).isEqualTo(2);
    }

    @Test
    void deletesReadyPackageAndReleasesItsNameForReupload() throws Exception {
        DataPackageResponse response = service.upload(adminId, zip("delete-me.zip",
                "delete-me/0/human/000001.obj", "v 0 0 0\n"));
        Path published = Paths.get(storageRoot).toAbsolutePath().resolve(response.getContentStoragePath());

        service.deletePackage(response.getId());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM data_packages WHERE id = ?", Long.class, response.getId())).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM data_groups", Long.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM data_frames", Long.class)).isZero();
        assertThat(Files.exists(published)).isFalse();
        assertThat(service.upload(adminId, zip("delete-me.zip", "delete-me/0/human/000002.obj", "v 0 0 0\n")).getStatus().name()).isEqualTo("READY");
    }

    @Test
    void listsOnlyCurrentPagePackageProgressFromTaskCounters() throws Exception {
        DataPackageResponse uploaded = service.upload(adminId, zip("progress-count.zip",
                "progress-count/0/human/000001.obj", "v 0 0 0\n",
                "progress-count/0/human/000002.obj", "v 1 1 1\n",
                "progress-count/0/human/000003.obj", "v 2 2 2\n"));
        Long groupId = service.listGroups(uploaded.getId()).get(0).getId();
        jdbcTemplate.update("INSERT INTO annotation_tasks (id, group_id, assignee_id, status, submitted_frame_count, completed_frame_count, created_at, updated_at) VALUES (900, ?, ?, 'ASSIGNED', 2, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)", groupId, adminId);

        DataPackageResponse item = service.listPackages(1, 10).getRecords().get(0);

        assertThat(item.getPackageName()).isEqualTo("progress-count");
        assertThat(item.getFrameCount()).isEqualTo(3L);
        assertThat(item.getSubmittedFrameCount()).isEqualTo(2L);
        assertThat(item.getCompletedFrameCount()).isEqualTo(1L);
    }

    private void ensureTaskType() {
        if (taskTypeRepository.findByCodeAndEnabledTrue("POINT_CLOUD_POSE").isPresent()) return;
        TaskType type = new TaskType(); LocalDateTime now = LocalDateTime.now();
        type.setCode("POINT_CLOUD_POSE"); type.setName("点云骨架姿态标注"); type.setEnabled(true); type.setCreatedAt(now); type.setUpdatedAt(now);
        taskTypeRepository.save(type);
    }

    private Long createAdmin() {
        UserAccount user = new UserAccount(); user.setUsername("admin"); user.setDisplayName("Test Admin");
        user.setPasswordHash(passwordEncoder.encode("123456")); user.setRole(UserRole.ADMIN); user.setEnabled(true);
        return userRepository.save(user).getId();
    }

    private MockMultipartFile zip(String filename, String... entries) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (int index = 0; index < entries.length; index += 2) {
                zip.putNextEntry(new ZipEntry(entries[index])); zip.write(entries[index + 1].getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            }
        }
        return new MockMultipartFile("file", filename, "application/zip", output.toByteArray());
    }
}
