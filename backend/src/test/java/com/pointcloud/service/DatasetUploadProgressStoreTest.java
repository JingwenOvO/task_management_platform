package com.pointcloud.service;

import com.pointcloud.domain.DatasetStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DatasetUploadProgressStoreTest {

    private final DatasetUploadProgressStore store = new DatasetUploadProgressStore();

    @Test
    void computesProgressAndKeepsFailureReason() {
        store.start(7L);
        store.update(7L, DatasetStatus.PARSING, "正在写入帧记录", 30, 120);

        assertThat(store.get(7L).getProgressPercent()).isEqualTo(25);
        store.fail(7L, "OBJ 文件格式错误");
        assertThat(store.get(7L).getStatus()).isEqualTo(DatasetStatus.FAILED);
        assertThat(store.get(7L).getFailureReason()).isEqualTo("OBJ 文件格式错误");
    }
}
