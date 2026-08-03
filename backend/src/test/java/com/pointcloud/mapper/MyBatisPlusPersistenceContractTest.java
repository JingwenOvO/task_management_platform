package com.pointcloud.mapper;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 新的数据包存储链路必须由 MyBatis-Plus Mapper 提供。 */
class MyBatisPlusPersistenceContractTest {

    @Test
    void exposesMappersForPackageGroupAndFrameTables() throws Exception {
        assertThat(Class.forName("com.pointcloud.mapper.DataPackageMapper")).isNotNull();
        assertThat(Class.forName("com.pointcloud.mapper.DataGroupMapper")).isNotNull();
        assertThat(Class.forName("com.pointcloud.mapper.DataFrameMapper")).isNotNull();
        assertThat(Class.forName("com.pointcloud.mapper.AnnotationTaskMapper")).isNotNull();
        assertThat(Class.forName("com.pointcloud.mapper.AnnotationTaskFrameMapper")).isNotNull();
    }
}
