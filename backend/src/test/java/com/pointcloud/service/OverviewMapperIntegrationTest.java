package com.pointcloud.service;

import com.pointcloud.dto.OverviewQueryRows;
import com.pointcloud.mapper.OverviewMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:overviewprogress;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=none"
})
class OverviewMapperIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private OverviewMapper mapper;

    @BeforeEach
    void prepareSchema() {
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE data_packages (id BIGINT PRIMARY KEY, package_name VARCHAR(255))");
        jdbc.execute("CREATE TABLE data_groups (id BIGINT PRIMARY KEY, package_id BIGINT, group_name VARCHAR(128), frame_count INT)");
        jdbc.execute("CREATE TABLE users (id BIGINT PRIMARY KEY, username VARCHAR(64), display_name VARCHAR(128), role VARCHAR(32))");
        jdbc.execute("CREATE TABLE annotation_tasks (id BIGINT PRIMARY KEY, group_id BIGINT, assignee_id BIGINT, status VARCHAR(32), submitted_frame_count INT, completed_frame_count INT)");
    }

    @Test
    void aggregatesOverviewFromGroupTaskCountersWithoutFrameTaskTable() {
        jdbc.update("INSERT INTO data_packages VALUES (1, 'sample')");
        jdbc.update("INSERT INTO data_groups VALUES (10, 1, '0', 3)");
        jdbc.update("INSERT INTO users VALUES (7, 'annotator', '标注员', 'ANNOTATOR')");
        jdbc.update("INSERT INTO annotation_tasks VALUES (100, 10, 7, 'PENDING_REVIEW', 2, 1)");

        OverviewQueryRows.Global global = mapper.global();
        OverviewQueryRows.PackageRisk packageRisk = mapper.packageRisks().get(0);
        OverviewQueryRows.Person person = mapper.personRanks().get(0);

        assertThat(global.getTotalFrameCount()).isEqualTo(3);
        assertThat(global.getCompletedFrameCount()).isEqualTo(1);
        assertThat(global.getPendingReviewFrameCount()).isEqualTo(1);
        assertThat(packageRisk.getSubmittedFrameCount()).isEqualTo(2);
        assertThat(packageRisk.getCompletedFrameCount()).isEqualTo(1);
        assertThat(person.getCompletedFrameCount()).isEqualTo(1);
    }
}
