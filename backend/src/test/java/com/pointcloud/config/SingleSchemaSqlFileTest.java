package com.pointcloud.config;

import com.pointcloud.domain.TaskStatus;
import com.pointcloud.entity.AnnotationTaskRecord;
import com.pointcloud.entity.TaskAssignmentLogRecord;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** 数据库初始化仅依赖 sql 目录下的一份完整脚本。 */
class SingleSchemaSqlFileTest {

    @Test
    void keepsOneExecutableSchemaFileWithAllRequiredStructures() throws IOException {
        Path sqlDirectory = Paths.get("..", "sql").toAbsolutePath().normalize();
        Path schemaFile = sqlDirectory.resolve("pointcloud_annotation_schema.sql");

        try (Stream<Path> files = Files.walk(sqlDirectory)) {
            assertThat(files.filter(path -> path.toString().endsWith(".sql")).count()).isEqualTo(1);
        }

        String script = new String(Files.readAllBytes(schemaFile), StandardCharsets.UTF_8);
        assertThat(script).contains("CREATE DATABASE IF NOT EXISTS pointcloud_db");
        assertThat(script).contains("CREATE TABLE users");
        assertThat(script).contains("CREATE TABLE data_packages");
        assertThat(script).contains("CREATE TABLE data_groups");
        assertThat(script).contains("archive_storage_path");
        assertThat(script).contains("content_storage_path");
        assertThat(script).contains("human_storage_path");
        assertThat(script).contains("CREATE TABLE annotation_task_frames");
        assertThat(script).contains("CREATE TABLE task_submission_frames");
        assertThat(script).contains("CREATE TABLE task_submission_errors");
        assertThat(script).contains("'admin'");
        assertThat(script).contains("CREATE TABLE annotation_tasks");
        assertThat(script).doesNotContain("task_code VARCHAR");
        assertThat(script).contains("CREATE TABLE task_assignment_logs");
        assertThat(script).contains("assignee_id BIGINT NOT NULL");
        assertThat(script).doesNotContain("from_user_id");
        assertThat(script).doesNotContain("to_user_id");
        assertThat(script).doesNotContain("reason VARCHAR");
        assertThat(script).doesNotContain("CREATE TABLE datasets");
        assertThat(script).doesNotContain("CREATE TABLE dataset_sequences");
        assertThat(TaskStatus.values()).contains(TaskStatus.REJECTED);
        assertThat(fieldNames(AnnotationTaskRecord.class)).doesNotContain("taskCode");
        assertThat(fieldNames(TaskAssignmentLogRecord.class))
                .contains("assigneeId")
                .doesNotContain("fromUserId", "toUserId", "reason");
    }

    private String[] fieldNames(Class<?> type) {
        Field[] fields = type.getDeclaredFields();
        String[] names = new String[fields.length];
        for (int index = 0; index < fields.length; index++) names[index] = fields[index].getName();
        return names;
    }
}
