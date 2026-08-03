package com.pointcloud.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Makes the default local H2 development database compatible with the current
 * data_packages schema. MySQL pointcloud_db is deliberately left untouched.
 */
@Component
public class H2LegacySchemaMigrator implements ApplicationRunner {

    private static final String[] RENAMED_LEGACY_TABLES = {
            "data_frames", "annotation_task_frames", "annotation_tasks", "task_assignment_logs",
            "task_submissions", "task_submission_frames", "task_submission_errors", "task_reviews"
    };
    private static final String[] CURRENT_DATA_TABLES = {
            "data_packages", "data_groups", "data_frames", "annotation_tasks",
            "annotation_task_frames", "task_assignment_logs", "task_submissions",
            "task_submission_frames", "task_submission_errors", "task_reviews"
    };

    private final DataSource dataSource;
    private final Path schemaPath;

    @Autowired
    public H2LegacySchemaMigrator(DataSource dataSource,
                                  @Value("$" + "{app.schema-file:../sql/pointcloud_annotation_schema.sql}") String schemaFile) {
        this(dataSource, Paths.get(schemaFile));
    }

    H2LegacySchemaMigrator(DataSource dataSource, Path schemaPath) {
        this.dataSource = dataSource;
        this.schemaPath = schemaPath.toAbsolutePath().normalize();
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        migrateIfLegacyH2();
    }

    void migrateIfLegacyH2() throws SQLException, IOException {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metadata = connection.getMetaData();
            if (!"H2".equalsIgnoreCase(metadata.getDatabaseProductName())
                    || !tableExists(connection, "datasets")
                    || currentDataSchemaIsComplete(connection)) {
                return;
            }
            if (!Files.isRegularFile(schemaPath)) {
                throw new IllegalStateException("未找到统一建表脚本：" + schemaPath);
            }
            renameConflictingLegacyTables(connection);
            executeCurrentSchema(connection);
            System.out.println("已将本地 H2 旧数据集表迁移为当前 data_packages 数据结构；旧表保留为 legacy_*。");
        }
    }

    private void renameConflictingLegacyTables(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String table : RENAMED_LEGACY_TABLES) {
                if (!tableExists(connection, table)) {
                    continue;
                }
                String legacyName = "legacy_" + table + "_pre_data_packages";
                if (tableExists(connection, legacyName)) {
                    // A previous run already preserved this old table and may
                    // have created the replacement before stopping. Continue
                    // the remaining statements without touching either table.
                    continue;
                }
                statement.execute("ALTER TABLE " + table + " RENAME TO " + legacyName);
            }
        }
    }

    private void executeCurrentSchema(Connection connection) throws IOException, SQLException {
        StringBuilder content = new StringBuilder();
        for (String line : Files.readAllLines(schemaPath, StandardCharsets.UTF_8)) {
            if (!line.trim().startsWith("--")) {
                content.append(line).append('\n');
            }
        }
        try (Statement statement = connection.createStatement()) {
            for (String part : content.toString().split(";")) {
                String sql = part.trim();
                if (sql.isEmpty() || isMySqlDatabaseStatement(sql) || isExistingBaseTableStatement(sql)
                        || isInitialBaseDataStatement(sql)) {
                    continue;
                }
                String tableName = createdTableName(sql);
                if (tableName != null && tableExists(connection, tableName)) {
                    continue;
                }
                // H2 keeps constraint names globally unique even when a legacy
                // table is renamed. Let H2 generate fresh names for the new schema.
                statement.execute(sql.replaceAll("(?i)\\bCONSTRAINT\\s+[A-Za-z0-9_]+\\s+", ""));
            }
        }
    }

    private boolean isMySqlDatabaseStatement(String sql) {
        String normalized = sql.toLowerCase();
        return normalized.startsWith("create database") || normalized.startsWith("use ");
    }

    private boolean isExistingBaseTableStatement(String sql) {
        String normalized = sql.toLowerCase();
        return normalized.startsWith("create table task_types")
                || normalized.startsWith("create table users")
                || normalized.startsWith("create table user_task_qualifications");
    }

    private boolean isInitialBaseDataStatement(String sql) {
        String normalized = sql.toLowerCase();
        return normalized.startsWith("insert into users") || normalized.startsWith("insert into task_types");
    }

    private String createdTableName(String sql) {
        String normalized = sql.toLowerCase().trim();
        if (!normalized.startsWith("create table ")) {
            return null;
        }
        String remaining = normalized.substring("create table ".length()).trim();
        if (remaining.startsWith("if not exists ")) {
            remaining = remaining.substring("if not exists ".length()).trim();
        }
        int end = 0;
        while (end < remaining.length()
                && (Character.isLetterOrDigit(remaining.charAt(end)) || remaining.charAt(end) == '_')) {
            end++;
        }
        return end == 0 ? null : remaining.substring(0, end);
    }

    private boolean currentDataSchemaIsComplete(Connection connection) throws SQLException {
        for (String table : CURRENT_DATA_TABLES) {
            if (!tableExists(connection, table)) {
                return false;
            }
        }
        return true;
    }

    private boolean tableExists(Connection connection, String tableName) throws SQLException {
        try (java.sql.ResultSet result = connection.getMetaData().getTables(null, null, tableName, new String[]{"TABLE"})) {
            if (result.next()) {
                return true;
            }
        }
        try (java.sql.ResultSet result = connection.getMetaData().getTables(null, null,
                tableName.toUpperCase(), new String[]{"TABLE"})) {
            return result.next();
        }
    }
}
