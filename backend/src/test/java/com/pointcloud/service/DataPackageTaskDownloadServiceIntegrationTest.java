package com.pointcloud.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "app.storage.root=./target/review-download-storage",
        "spring.datasource.url=jdbc:h2:mem:reviewdownload;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=none"
})
class DataPackageTaskDownloadServiceIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DataPackageTaskDownloadService service;

    private Path storageRoot;

    @BeforeEach
    void prepareSchema() throws Exception {
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE data_packages (id BIGINT PRIMARY KEY, package_name VARCHAR(255), original_filename VARCHAR(512), task_type_id BIGINT, status VARCHAR(32), archive_storage_path VARCHAR(1024), content_storage_path VARCHAR(1024), sha256 VARCHAR(64), size_bytes BIGINT, uploaded_by BIGINT, failure_reason TEXT, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE data_groups (id BIGINT PRIMARY KEY, package_id BIGINT, group_name VARCHAR(128), storage_path VARCHAR(1024), human_storage_path VARCHAR(1024), frame_count INT, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE annotation_tasks (id BIGINT PRIMARY KEY, group_id BIGINT, assignee_id BIGINT, status VARCHAR(32), submitted_frame_count INT NOT NULL DEFAULT 0, completed_frame_count INT NOT NULL DEFAULT 0, assigned_at TIMESTAMP, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.execute("CREATE TABLE task_submissions (id BIGINT PRIMARY KEY, task_id BIGINT, version INT, submitted_by BIGINT, status VARCHAR(32), archive_storage_path VARCHAR(1024), archive_sha256 VARCHAR(64), archive_size_bytes BIGINT, manifest_json TEXT, submitted_at TIMESTAMP, created_at TIMESTAMP, updated_at TIMESTAMP)");
        jdbc.update("INSERT INTO data_packages (id, package_name) VALUES (1, 'sample')");
        jdbc.update("INSERT INTO data_groups (id, package_id, group_name) VALUES (2, 1, '0')");
        jdbc.update("INSERT INTO annotation_tasks (id, group_id, assignee_id, status) VALUES (4, 2, 8, 'PENDING_REVIEW')");
        jdbc.update("INSERT INTO task_submissions (id, task_id, version, submitted_by, status, archive_storage_path) VALUES (9, 4, 2, 8, 'PENDING_REVIEW', 'submissions/4/2/result.zip')");

        storageRoot = Paths.get("./target/review-download-storage").toAbsolutePath().normalize();
        Path archive = storageRoot.resolve("submissions/4/2/result.zip");
        Files.createDirectories(archive.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            write(zip, "arbitrary/000001_skeleton.obj", "v 0 0 0\n");
            write(zip, "arbitrary/000001_skeleton.json", "{\"joints\":{}}");
        }
    }

    @Test
    void rebuildsReviewDownloadFromLatestSubmissionWhenCurrentSkeleDirectoryIsMissing() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.downloadSubmissionResults(4L, response);

        assertThat(response.getContentAsByteArray()).isNotEmpty();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(zip.getNextEntry().getName()).isEqualTo("sample/0/skele/000001_skeleton.obj");
            assertThat(zip.getNextEntry().getName()).isEqualTo("sample/0/skele/000001_skeleton.json");
        }
    }

    private void write(ZipOutputStream zip, String name, String body) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(body.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
