package com.pointcloud.config;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertTrue;

class H2LegacySchemaMigratorTest {

    @Test
    void migratesLegacyH2TablesToTheCurrentDataPackageSchemaWithoutDroppingThem() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:legacy_migration;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE users (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE task_types (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE user_task_qualifications (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE datasets (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE data_frames (id BIGINT PRIMARY KEY, group_id BIGINT NOT NULL, "
                    + "frame_name VARCHAR(255), storage_path VARCHAR(1024), sha256 VARCHAR(64), size_bytes BIGINT)");
            statement.execute("CREATE TABLE annotation_tasks (id BIGINT PRIMARY KEY, assignee_id BIGINT, "
                    + "CONSTRAINT fk_task_assignee FOREIGN KEY (assignee_id) REFERENCES users(id))");
            statement.execute("CREATE TABLE task_submissions (id BIGINT PRIMARY KEY)");
        }

        new H2LegacySchemaMigrator(dataSource, Paths.get("..", "sql", "pointcloud_annotation_schema.sql"))
                .migrateIfLegacyH2();

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            assertTrue(tableExists(statement, "data_packages"));
            assertTrue(tableExists(statement, "data_groups"));
            assertTrue(tableExists(statement, "legacy_data_frames_pre_data_packages"));
            assertTrue(tableExists(statement, "legacy_annotation_tasks_pre_data_packages"));
            assertTrue(tableExists(statement, "legacy_task_submissions_pre_data_packages"));
            assertTrue(tableExists(statement, "datasets"));
        }
    }

    @Test
    void resumesAfterAConflictWasAlreadyRenamedInAnEarlierMigrationAttempt() throws Exception {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:legacy_resume;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE users (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE task_types (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE user_task_qualifications (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE datasets (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE legacy_data_frames_pre_data_packages (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE data_frames (id BIGINT PRIMARY KEY, group_id BIGINT NOT NULL, "
                    + "frame_name VARCHAR(255), storage_path VARCHAR(1024), sha256 VARCHAR(64), size_bytes BIGINT)");
        }

        new H2LegacySchemaMigrator(dataSource, Paths.get("..", "sql", "pointcloud_annotation_schema.sql"))
                .migrateIfLegacyH2();

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            assertTrue(tableExists(statement, "data_packages"));
            assertTrue(tableExists(statement, "annotation_tasks"));
            assertTrue(tableExists(statement, "legacy_data_frames_pre_data_packages"));
        }
    }

    private boolean tableExists(Statement statement, String name) throws Exception {
        try (ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = 'public' AND table_name = '" + name + "'")) {
            resultSet.next();
            return resultSet.getInt(1) == 1;
        }
    }
}
