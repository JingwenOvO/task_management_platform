package com.pointcloud.service;

import com.pointcloud.domain.DatasetStatus;
import com.pointcloud.dto.DataPackageUploadProgressResponse;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class DatasetUploadProgressStore {

    private final Map<Long, DataPackageUploadProgressResponse> values = new ConcurrentHashMap<>();

    public DataPackageUploadProgressResponse start(Long packageId) {
        return put(packageId, DatasetStatus.UPLOADING, "等待解析", 0, 0, 0, null);
    }

    public DataPackageUploadProgressResponse update(Long packageId, DatasetStatus status, String stage,
                                                    long processedFrames, long totalFrames) {
        int percent = totalFrames <= 0 ? 0 : (int) Math.min(99, processedFrames * 100 / totalFrames);
        return put(packageId, status, stage, processedFrames, totalFrames, percent, null);
    }

    public DataPackageUploadProgressResponse complete(Long packageId, long totalFrames) {
        return put(packageId, DatasetStatus.READY, "解析完成", totalFrames, totalFrames, 100, null);
    }

    public DataPackageUploadProgressResponse fail(Long packageId, String failureReason) {
        return put(packageId, DatasetStatus.FAILED, "解析失败", 0, 0, 0, failureReason);
    }

    public DataPackageUploadProgressResponse get(Long packageId) {
        return values.get(packageId);
    }

    private DataPackageUploadProgressResponse put(Long packageId, DatasetStatus status, String stage,
                                                  long processedFrames, long totalFrames, int progressPercent,
                                                  String failureReason) {
        DataPackageUploadProgressResponse value = new DataPackageUploadProgressResponse(packageId, status, stage,
                processedFrames, totalFrames, progressPercent, failureReason);
        values.put(packageId, value);
        return value;
    }
}
