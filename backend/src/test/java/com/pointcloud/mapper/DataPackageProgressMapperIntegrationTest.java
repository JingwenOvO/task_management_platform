package com.pointcloud.mapper;

import com.pointcloud.dto.DataPackageProgressRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:packageprogressmapper;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.jpa.hibernate.ddl-auto=none"
})
class DataPackageProgressMapperIntegrationTest {

    @Autowired private DataPackageMapper dataPackageMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DROP ALL OBJECTS");
        jdbcTemplate.execute("CREATE TABLE data_groups (id BIGINT PRIMARY KEY, package_id BIGINT NOT NULL, group_name VARCHAR(128) NOT NULL, frame_count INT NOT NULL)");
        jdbcTemplate.execute("CREATE TABLE annotation_tasks (id BIGINT PRIMARY KEY, group_id BIGINT NOT NULL, submitted_frame_count INT NOT NULL DEFAULT 0, completed_frame_count INT NOT NULL DEFAULT 0)");
    }

    @Test
    void aggregatesPackageProgressFromGroupAndTaskCountersWithoutFrameTables() {
        jdbcTemplate.update("INSERT INTO data_groups (id, package_id, group_name, frame_count) VALUES (10, 1, '0', 3)");
        jdbcTemplate.update("INSERT INTO annotation_tasks (id, group_id, submitted_frame_count, completed_frame_count) VALUES (100, 10, 2, 1)");

        DataPackageProgressRow progress = dataPackageMapper.selectProgressByPackageIds(List.of(1L)).get(0);

        assertThat(progress.getPackageId()).isEqualTo(1L);
        assertThat(progress.getGroupCount()).isEqualTo(1L);
        assertThat(progress.getFrameCount()).isEqualTo(3L);
        assertThat(progress.getSubmittedFrameCount()).isEqualTo(2L);
        assertThat(progress.getCompletedFrameCount()).isEqualTo(1L);
    }
}
