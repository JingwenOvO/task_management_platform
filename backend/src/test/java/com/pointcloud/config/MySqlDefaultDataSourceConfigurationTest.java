package com.pointcloud.config;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

class MySqlDefaultDataSourceConfigurationTest {

    @Test
    void productionDefaultTargetsPointcloudDbInMySql() throws Exception {
        String yaml = new String(Files.readAllBytes(Paths.get("src", "main", "resources", "application.yml")),
                StandardCharsets.UTF_8);

        assertThat(yaml).contains("jdbc:mysql://127.0.0.1:3306/pointcloud_db");
        assertThat(yaml).contains("com.mysql.cj.jdbc.Driver");
    }
}
